package com.tombad8900.termuxtoolbox

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

/** Captures only bytes between private Bash OSC markers, across PTY frame boundaries. */
internal class TerminalCommandCapture(private val file: File) {
    private val lock = Any()
    private val pending = ArrayList<Byte>(24)
    private var output: BufferedOutputStream? = null
    private var active = false

    private val startMarker = byteArrayOf(
        0x1B, 0x5D, 0x37, 0x37, 0x37, 0x3B, 0x74, 0x62,
        0x78, 0x3B, 0x73, 0x74, 0x61, 0x72, 0x74, 0x07
    )
    private val endMarker = byteArrayOf(
        0x1B, 0x5D, 0x37, 0x37, 0x37, 0x3B, 0x74, 0x62,
        0x78, 0x3B, 0x65, 0x6E, 0x64, 0x07
    )

    fun accept(bytes: ByteArray) = synchronized(lock) {
        for (byte in bytes) {
            pending.add(byte)
            drainPending()
        }
    }

    private fun drainPending() {
        while (pending.isNotEmpty()) {
            when {
                startsWith(pending, startMarker) -> {
                    repeat(startMarker.size) { pending.removeAt(0) }
                    if (!active) beginCapture()
                }
                startsWith(pending, endMarker) -> {
                    repeat(endMarker.size) { pending.removeAt(0) }
                    finishCapture()
                }
                isPrefixOf(pending, startMarker) || isPrefixOf(pending, endMarker) -> return
                else -> {
                    val value = pending.removeAt(0)
                    if (active) output?.write(value.toInt() and 0xFF)
                }
            }
        }
    }

    private fun startsWith(value: List<Byte>, marker: ByteArray): Boolean {
        if (value.size < marker.size) return false
        for (index in marker.indices) if (value[index] != marker[index]) return false
        return true
    }

    private fun isPrefixOf(value: List<Byte>, marker: ByteArray): Boolean {
        if (value.size >= marker.size) return false
        for (index in value.indices) if (value[index] != marker[index]) return false
        return true
    }

    private fun beginCapture() {
        finishCapture()
        file.parentFile?.mkdirs()
        output = BufferedOutputStream(FileOutputStream(file, false))
        active = true
    }

    private fun finishCapture() {
        active = false
        try { output?.flush() } catch (_: Exception) {}
        try { output?.close() } catch (_: Exception) {}
        output = null
    }

    fun readLatestText(): String = synchronized(lock) {
        output?.flush()
        if (!file.isFile) return@synchronized ""
        val raw = String(file.readBytes(), Charsets.UTF_8)
        val ansi = Regex(
            "\u001B(?:\\[[0-?]*[ -/]*[@-~]|\\][^\u0007]*(?:\u0007|\u001B\\\\)|[PX^_].*?\u001B\\\\|[()][0-9A-Z]|[*+][0-9A-Z]|[-./][0-9A-Z]|[@-_])",
            setOf(RegexOption.DOT_MATCHES_ALL)
        )
        ansi.replace(raw, "")
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace("\u0008", "")
    }

    fun dispose() = synchronized(lock) {
        finishCapture()
        pending.clear()
        try { file.delete() } catch (_: Exception) {}
    }
}
