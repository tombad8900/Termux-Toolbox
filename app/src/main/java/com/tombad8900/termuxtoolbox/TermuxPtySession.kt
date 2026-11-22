package com.tombad8900.termuxtoolbox

import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

internal data class OwnedPersistentTerminalSession(val name: String, val cwd: String)

/** One authenticated socket owns exactly one remote PTY session. */
class TermuxPtySession private constructor(
    private val socket: Socket,
    private val reader: BufferedReader,
    private val writer: BufferedWriter,
    val sessionId: String,
    val captureEnabled: Boolean,
    private val onOutput: (String, String) -> Unit,
    private val onCapture: ((String, String) -> Unit)?,
    private val onExit: (String, Int) -> Unit,
    private val onError: (String) -> Unit
) {
    private val closed = AtomicBoolean(false)
    private val readerStarted = AtomicBoolean(false)
    private val writeLock = Any()
    private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "ToolboxPtyWrite-" + sessionId).apply { isDaemon = true }
    }

    fun startReader() {
        if (!readerStarted.compareAndSet(false, true) || closed.get()) return
        Thread({
            try {
                while (!closed.get()) {
                    val line = reader.readLine() ?: break
                    val frame = JSONObject(line)
                    when (frame.optString("event")) {
                        "output" -> {
                            val encoded = frame.optString("data")
                            if (encoded.isNotEmpty()) onOutput(sessionId, encoded)
                        }
                        "capture" -> {
                            val encoded = frame.optString("data")
                            if (encoded.isNotEmpty()) onCapture?.invoke(sessionId, encoded)
                        }
                        "exit" -> {
                            onExit(sessionId, frame.optInt("exit_code", -1))
                            break
                        }
                        else -> if (frame.optString("status") == "ERROR") {
                            onError(frame.optString("message", "خطأ في جلسة الطرفية"))
                        }
                    }
                }
            } catch (e: Exception) {
                if (!closed.get()) onError("انقطع اتصال جلسة الطرفية: " +
                    (e.message ?: e.javaClass.simpleName))
            }
        }, "ToolboxPtyRead-" + sessionId).apply { isDaemon = true; start() }
    }

    fun sendInput(base64Data: String) {
        if (closed.get() || base64Data.length > 90000 ||
            !base64Data.matches(Regex("[A-Za-z0-9+/]*={0,2}"))) return
        enqueue(JSONObject().put("action", "input").put("session", sessionId).put("data", base64Data))
    }

    fun resize(rows: Int, cols: Int) {
        if (closed.get() || rows !in 2..300 || cols !in 10..500) return
        enqueue(JSONObject().put("action", "resize").put("session", sessionId)
            .put("rows", rows).put("cols", cols))
    }

    private fun enqueue(frame: JSONObject) {
        try {
            ioExecutor.execute {
                if (closed.get()) return@execute
                try {
                    synchronized(writeLock) {
                        writer.write(frame.toString())
                        writer.newLine()
                        writer.flush()
                    }
                } catch (e: Exception) {
                    if (!closed.get()) onError("تعذر إرسال البيانات للطرفية: " +
                        (e.message ?: e.javaClass.simpleName))
                }
            }
        } catch (_: Exception) {
            // The session is already being closed.
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            ioExecutor.execute {
                try {
                    synchronized(writeLock) {
                        writer.write(JSONObject().put("action", "close")
                            .put("session", sessionId).toString())
                        writer.newLine()
                        writer.flush()
                    }
                } catch (_: Exception) {
                } finally {
                    try { socket.close() } catch (_: Exception) {}
                }
            }
            ioExecutor.shutdown()
        } catch (_: Exception) {
            try { socket.close() } catch (_: Exception) {}
            ioExecutor.shutdownNow()
        }
    }

    companion object {
        internal fun listOwnedPersistentSessions(
            endpoint: TermuxBridgeEndpoint
        ): List<OwnedPersistentTerminalSession> {
            require(endpoint.port in 1024..65535)
            require(endpoint.token.matches(Regex("[0-9a-f]{64}")))
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress("127.0.0.1", endpoint.port), 5000)
                socket.soTimeout = 5000
                val reader = BufferedReader(
                    InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)
                )
                val writer = BufferedWriter(
                    OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)
                )
                fun send(frame: JSONObject) {
                    writer.write(frame.toString())
                    writer.newLine()
                    writer.flush()
                }
                send(JSONObject().put("token", endpoint.token))
                val auth = reader.readLine() ?: error("لم يصل رد المصادقة")
                check(JSONObject(auth).optString("status") == "AUTH_OK") {
                    "فشلت مصادقة خدمة Termux"
                }
                send(JSONObject().put("action", "list_owned"))
                val line = reader.readLine() ?: error("لم يصل رد فحص الجلسات")
                val response = JSONObject(line)
                check(response.optString("status") == "OWNED_SESSIONS") {
                    response.optString("message", "تعذر فحص جلسات Toolbox")
                }
                val array = response.optJSONArray("sessions") ?: org.json.JSONArray()
                val result = mutableListOf<OwnedPersistentTerminalSession>()
                for (index in 0 until minOf(array.length(), 128)) {
                    val item = array.optJSONObject(index) ?: continue
                    val name = item.optString("name")
                    val cwd = item.optString("cwd")
                    if (name.matches(Regex("tbx_[A-Za-z0-9_-]{1,44}")) && cwd.startsWith("/")) {
                        result.add(OwnedPersistentTerminalSession(name, cwd))
                    }
                }
                return result
            } finally {
                try { socket.close() } catch (_: Exception) {}
            }
        }

        fun destroyPersistent(
            endpoint: TermuxBridgeEndpoint,
            persistentName: String
        ): Boolean {
            require(persistentName.matches(Regex("tbx_[A-Za-z0-9_-]{1,44}"))) {
                "اسم الجلسة المستمرة غير صالح"
            }

            val socket = Socket()
            try {
                socket.connect(InetSocketAddress("127.0.0.1", endpoint.port), 5000)
                socket.soTimeout = 5000

                val reader = BufferedReader(
                    InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8)
                )
                val writer = BufferedWriter(
                    OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)
                )

                fun send(frame: JSONObject) {
                    writer.write(frame.toString())
                    writer.newLine()
                    writer.flush()
                }

                send(JSONObject().put("token", endpoint.token))
                val authLine = reader.readLine()
                    ?: throw IllegalStateException("لم يصل رد المصادقة")
                check(JSONObject(authLine).optString("status") == "AUTH_OK") {
                    "فشلت مصادقة خدمة Termux"
                }

                send(JSONObject()
                    .put("action", "destroy")
                    .put("persistent_name", persistentName))

                val responseLine = reader.readLine()
                    ?: throw IllegalStateException("لم يصل رد إنهاء الجلسة")
                val response = JSONObject(responseLine)
                check(response.optString("status") == "DESTROYED") {
                    response.optString("message", "تعذر إنهاء الجلسة")
                }
                return true
            } finally {
                try { socket.close() } catch (_: Exception) {}
            }
        }

        fun open(
            endpoint: TermuxBridgeEndpoint,
            cwd: String,
            rows: Int = 24,
            cols: Int = 80,
            onOutput: (String, String) -> Unit,
            onCapture: ((String, String) -> Unit)? = null,
            onExit: (String, Int) -> Unit,
            onError: (String) -> Unit,
            persistentName: String? = null,
            restoreOnly: Boolean = false
        ): TermuxPtySession {
            require(endpoint.port in 1024..65535)
            require(endpoint.token.matches(Regex("[0-9a-f]{64}")))
            require(cwd.startsWith("/") && !cwd.contains('\u0000'))
            require(rows in 2..300 && cols in 10..500)
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress("127.0.0.1", endpoint.port), 5000)
                socket.soTimeout = 7000
                val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))
                fun send(frame: JSONObject) {
                    writer.write(frame.toString())
                    writer.newLine()
                    writer.flush()
                }
                send(JSONObject().put("token", endpoint.token))
                val auth = reader.readLine() ?: error("لم يصل رد المصادقة")
                check(JSONObject(auth).optString("status") == "AUTH_OK") {
                    "رفضت خدمة Termux مصادقة الطرفية"
                }
                if (persistentName != null) {
                    require(persistentName.matches(Regex("tbx_[A-Za-z0-9_-]{1,44}"))) {
                        "اسم الجلسة المستمرة غير صالح"
                    }
                }
                require(!restoreOnly || persistentName != null) {
                    "استعادة الجلسة تتطلب اسم جلسة مستمرة"
                }
                val createFrame = JSONObject().put("action", "create").put("cwd", cwd)
                    .put("rows", rows).put("cols", cols).put("profile", true)
                if (persistentName != null) {
                    createFrame.put("persistent_name", persistentName)
                }
                if (restoreOnly) {
                    createFrame.put("restore_only", true)
                }
                send(createFrame)
                val createdLine = reader.readLine() ?: error("لم يصل رد إنشاء الجلسة")
                val created = JSONObject(createdLine)
                check(created.optString("status") == "CREATED") {
                    created.optString("message", "تعذر إنشاء جلسة PTY")
                }
                val id = created.optString("session")
                check(id.matches(Regex("[0-9a-f]{16}"))) { "معرّف جلسة PTY غير صالح" }
                val captureEnabled = created.optBoolean("capture_enabled", false)
                socket.soTimeout = 0
                return TermuxPtySession(socket, reader, writer, id, captureEnabled, onOutput, onCapture, onExit, onError)
            } catch (e: Exception) {
                try { socket.close() } catch (_: Exception) {}
                throw e
            }
        }
    }
}
