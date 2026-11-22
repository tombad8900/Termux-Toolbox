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
    fun read(): List<TransientTerminalSession> {
        return try {
            val raw = preferences.getString(KEY_ITEMS, "[]") ?: "[]"
            val array = JSONArray(raw)
            val result = mutableListOf<TransientTerminalSession>()
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                val name = item.optString("name")
                val cwd = item.optString("cwd")
                val label = item.optString("label")
                val createdAt = item.optLong("createdAt", 0L)
                val version = item.optInt("version", 0)
                if (name.matches(NAME_PATTERN) && cwd.startsWith("/") &&
                    label.isNotBlank() && createdAt > 0L && version == 1
                ) {
                    result.add(TransientTerminalSession(name, cwd, label, createdAt, version))
                }
            }
            result.distinctBy { it.persistentName }.takeLast(MAX_SESSIONS)
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun put(session: TransientTerminalSession) {
        val all = read().filterNot { it.persistentName == session.persistentName }.toMutableList()
        all.add(session)
        write(all.takeLast(MAX_SESSIONS))
    }

    @Synchronized
    fun remove(persistentName: String) {
        write(read().filterNot { it.persistentName == persistentName })
    }

    private fun write(items: List<TransientTerminalSession>) {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject()
                .put("version", item.version)
                .put("name", item.persistentName)
                .put("cwd", item.cwd)
                .put("label", item.label)
                .put("createdAt", item.createdAt))
        }
        check(preferences.edit().putString(KEY_ITEMS, array.toString()).commit()) {
            "تعذر حفظ سجل الجلسات المؤقتة"
        }
    }

    private companion object {
        const val KEY_ITEMS = "items"
        const val MAX_SESSIONS = 4
        val NAME_PATTERN = Regex("tbx_[A-Za-z0-9_-]{1,44}")
    }
}
