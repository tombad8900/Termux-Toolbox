package com.tombad8900.termuxtoolbox

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

internal data class TransientTerminalSession(
    val persistentName: String,
    val cwd: String,
    val label: String,
    val createdAt: Long,
    val version: Int = 1
)

/**
 * Crash-recovery index for temporary sessions only.
 * It stores identifiers and display metadata, never commands or terminal output.
 */
internal class TransientTerminalSessionStore(context: Context) {
    private val preferences = context.getSharedPreferences(
        "terminal_transient_sessions", Context.MODE_PRIVATE
    )

    @Synchronized
    fun read(): List<TransientTerminalSession> = readValidated() ?: emptyList()

    @Synchronized
    fun put(session: TransientTerminalSession): Boolean {
        if (!session.persistentName.matches(NAME_PATTERN) ||
            !session.cwd.startsWith("/") || session.label.isBlank() ||
            session.createdAt <= 0L || session.version != 1
        ) return false

        // Fail closed on corrupt/unknown data: never overwrite records we cannot parse.
        val all = readValidated()?.toMutableList() ?: return false
        val existing = all.indexOfFirst { it.persistentName == session.persistentName }
        if (existing >= 0) {
            all[existing] = session
        } else {
            // Do not silently evict an older live tmux session from the recovery index.
            if (all.size >= MAX_SESSIONS) return false
            all.add(session)
        }
        return write(all)
    }

    @Synchronized
    fun remove(persistentName: String): Boolean {
        val all = readValidated()?.toMutableList() ?: return false
        return write(all.filterNot { it.persistentName == persistentName })
    }

    private fun readValidated(): List<TransientTerminalSession>? {
        return try {
            val raw = preferences.getString(KEY_ITEMS, "[]") ?: "[]"
            val array = JSONArray(raw)
            if (array.length() > MAX_SESSIONS) return null
            val result = mutableListOf<TransientTerminalSession>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: return null
                val name = item.optString("name")
                val cwd = item.optString("cwd")
                val label = item.optString("label")
                val createdAt = item.optLong("createdAt", 0L)
                val version = item.optInt("version", 0)
                if (!name.matches(NAME_PATTERN) || !cwd.startsWith("/") ||
                    label.isBlank() || createdAt <= 0L || version != 1
                ) return null
                result.add(TransientTerminalSession(name, cwd, label, createdAt, version))
            }
            if (result.map { it.persistentName }.distinct().size != result.size) return null
            result
        } catch (_: Exception) {
            null
        }
    }

    private fun write(items: List<TransientTerminalSession>): Boolean {
        if (items.size > MAX_SESSIONS) return false
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject()
                .put("version", item.version)
                .put("name", item.persistentName)
                .put("cwd", item.cwd)
                .put("label", item.label)
                .put("createdAt", item.createdAt))
        }
        return preferences.edit().putString(KEY_ITEMS, array.toString()).commit()
    }

    private companion object {
        const val KEY_ITEMS = "items"
        const val MAX_SESSIONS = 4
        val NAME_PATTERN = Regex("tbx_[A-Za-z0-9_-]{1,44}")
    }
}
