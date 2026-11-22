package com.tombad8900.termuxtoolbox

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import android.util.Log

/** Captures only bytes between private Bash OSC markers, across PTY frame boundaries. */
internal class TerminalCommandCapture(private val file: File) {
    private val lock = Any()
    private val pending = ArrayList<Byte>(24)
    private var output: BufferedOutputStream? = null
    private var active = false
    private var batchMode = false
    private var batchHasOutput = false
    private val traceFile = File(file.parentFile, "TBX_CAPTURE.log")

    init {
        runCatching { traceFile.writeText("") }
    }

    private fun trace(message: String) {
        val line = "${System.currentTimeMillis()} file=${file.name} thread=${Thread.currentThread().name} $message"
        Log.d("TBX_CAPTURE", line)
        runCatching { traceFile.appendText(line + "\\n") }
    }

    fun readDiagnostics(): String = synchronized(lock) {
        if (traceFile.isFile) traceFile.readText().takeLast(50000) else ""
    }

    private val startMarker = byteArrayOf(
        0x1B, 0x5D, 0x37, 0x37, 0x37, 0x3B, 0x74, 0x62,
        0x78, 0x3B, 0x73, 0x74, 0x61, 0x72, 0x74, 0x07
    )
    private val endMarker = byteArrayOf(
        0x1B, 0x5D, 0x37, 0x37, 0x37, 0x3B, 0x74, 0x62,
        0x78, 0x3B, 0x65, 0x6E, 0x64, 0x07
    )

    /** Marks a multiline paste as one copyable batch; ordinary single-line input keeps latest-command behavior. */
    fun noteInput(bytes: ByteArray) = synchronized(lock) {
        val input = String(bytes, Charsets.UTF_8)
        val hasLineBreak = input.any { it == '\n' || it == '\r' }
        val nonEmptyLines = input.split(Regex("[\\r\\n]+")).count { it.isNotBlank() }

        // xterm may deliver the pasted block first and its final Enter as a
        // separate CR-only onData event. That terminator belongs to the same
        // paste and must not cancel batch capture before the final command runs.
        val nextBatchMode = hasLineBreak && nonEmptyLines >= 2
        trace("noteInput bytes=${bytes.size} lineBreak=$hasLineBreak nonEmptyLines=$nonEmptyLines active=$active batchMode=$batchMode nextBatchMode=$nextBatchMode batchHasOutput=$batchHasOutput")
        if (nonEmptyLines == 0) return@synchronized

        batchMode = nextBatchMode
        batchHasOutput = false
        if (batchMode) resetForBatch()
    }

    /**
     * A prompt's PS0 start marker can already have opened capture when the
     * paste arrives. Truncate the previous result without ending that active
     * marker interval, otherwise the first command in the pasted batch has no
     * new PS0 marker to reopen capture and its output is lost.
     */
    private fun resetForBatch() {
        val resumeCapture = active
        trace("resetForBatch begin active=$active batchMode=$batchMode batchHasOutput=$batchHasOutput fileLength=${file.length()}")
        try { output?.flush() } catch (_: Exception) {}
        try { output?.close() } catch (_: Exception) {}
        output = null

        file.parentFile?.mkdirs()
        FileOutputStream(file, false).use { }

        active = resumeCapture
        if (resumeCapture) {
            output = BufferedOutputStream(FileOutputStream(file, true))
        }
        trace("resetForBatch end resumed=$resumeCapture fileLength=${file.length()}")
    }

    fun accept(bytes: ByteArray) = synchronized(lock) {
        trace("accept bytes=${bytes.size} pendingBefore=${pending.size} active=$active batchMode=$batchMode batchHasOutput=$batchHasOutput fileLength=${file.length()}")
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
                    trace("marker START activeBefore=$active batchMode=$batchMode batchHasOutput=$batchHasOutput pending=${pending.size}")
                    if (!active) beginCapture()
                }
                startsWith(pending, endMarker) -> {
                    repeat(endMarker.size) { pending.removeAt(0) }
                    trace("marker END activeBefore=$active batchMode=$batchMode batchHasOutput=$batchHasOutput pending=${pending.size}")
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
        val append = batchMode && batchHasOutput && file.isFile
        output = BufferedOutputStream(FileOutputStream(file, append))
        if (append && file.length() > 0L) {
            val lastByte = RandomAccessFile(file, "r").use { input ->
                input.seek(file.length() - 1L)
                input.read()
            }
            if (lastByte != 0x0A && lastByte != 0x0D) {
                output?.write('\n'.code)
            }
        }
        active = true
        trace("beginCapture append=$append batchMode=$batchMode batchHasOutput=$batchHasOutput fileLength=${file.length()}")
    }

    private fun finishCapture() {
        val wasActive = active
        active = false
        try { output?.flush() } catch (_: Exception) {}
        try { output?.close() } catch (_: Exception) {}
        output = null
        if (wasActive && batchMode && file.isFile && file.length() > 0L) {
            batchHasOutput = true
        }
        trace("finishCapture wasActive=$wasActive batchMode=$batchMode batchHasOutput=$batchHasOutput fileLength=${if (file.isFile) file.length() else -1L}")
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
