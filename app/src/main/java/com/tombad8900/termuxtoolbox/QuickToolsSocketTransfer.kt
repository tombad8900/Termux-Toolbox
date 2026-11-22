package com.tombad8900.termuxtoolbox

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One-shot, loopback-only transfer between this app and a Termux RUN_COMMAND process.
 * User data is sent over the socket, never embedded in RUN_COMMAND arguments or written to disk.
 */
class QuickToolsSocketTransfer(
    payload: ByteArray,
    timeoutMs: Long = 600_000L
) : Closeable {
    private val server = ServerSocket()
    private val completed = CountDownLatch(1)
    private val disposed = AtomicBoolean(false)
    private val expectedToken: ByteArray
    private val transferPayload: ByteArray
    @Volatile private var acceptedSocket: Socket? = null
    @Volatile private var response: ByteArray? = null
    @Volatile var failureReason: String? = null
        private set

    val port: Int
    val token: String

    init {
        require(payload.size <= MAX_PAYLOAD_BYTES) { "بيانات النقل أكبر من الحد المسموح." }
        transferPayload = payload.copyOf()
        val random = ByteArray(32).also { SecureRandom().nextBytes(it) }
        token = random.joinToString("") { "%02x".format(it.toInt() and 0xff) }
        expectedToken = token.toByteArray(Charsets.US_ASCII)

        server.reuseAddress = false
        server.bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 1)
        port = server.localPort
        val timeout = timeoutMs.coerceIn(1_000L, 620_000L).toInt()
        server.soTimeout = timeout

        Thread({ serve(timeout) }, "quicktools-local-transfer").apply {
            isDaemon = true
            start()
        }
    }

    private fun serve(timeout: Int) {
        try {
            var authenticated = false
            var attempts = 0
            while (!authenticated && attempts < MAX_AUTH_ATTEMPTS) {
                server.accept().use { socket ->
                    acceptedSocket = socket
                    socket.soTimeout = AUTH_TIMEOUT_MS
                    val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
                    val suppliedToken = try {
                        readToken(input)
                    } catch (_: Exception) {
                        attempts++
                        return@use
                    }
                    if (!MessageDigest.isEqual(expectedToken, suppliedToken)) {
                        attempts++
                        return@use
                    }

                    socket.soTimeout = timeout
                    val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream()))
                    val payload = transferPayload
                    output.writeInt(payload.size)
                    output.write(payload)
                    output.flush()
                    payload.fill(0)

                    val responseSize = input.readInt()
                    if (responseSize < 0 || responseSize > MAX_RESPONSE_BYTES) {
                        throw IOException("حجم استجابة النقل غير صالح.")
                    }
                    val received = ByteArray(responseSize)
                    input.readFully(received)
                    response = received
                    authenticated = true
                }
            }
            if (!authenticated) throw SecurityException("تعذر مصادقة اتصال Termux.")
        } catch (error: Exception) {
            if (!disposed.get()) {
                failureReason = error.message?.take(240) ?: "تعذر إكمال اتصال النقل المحلي."
            }
        } finally {
            try { acceptedSocket?.close() } catch (_: Exception) { }
            try { server.close() } catch (_: Exception) { }
            completed.countDown()
        }
    }

    private fun readToken(input: DataInputStream): ByteArray {
        val bytes = ByteArrayOutputStream()
        while (bytes.size() <= 128) {
            val value = input.read()
            if (value < 0) throw EOFException("انقطع الاتصال قبل المصادقة.")
            if (value == 10) return bytes.toByteArray()
            bytes.write(value)
        }
        throw IOException("رمز مصادقة النقل أطول من المتوقع.")
    }

    fun awaitResponse(waitMs: Long): ByteArray? {
        return try {
            if (completed.await(waitMs, TimeUnit.MILLISECONDS)) response else {
                failureReason = failureReason ?: "انتهت مهلة انتظار نتيجة النقل المحلي."
                null
            }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            failureReason = "تم إيقاف انتظار نتيجة النقل."
            null
        }
    }

    override fun close() {
        if (!disposed.compareAndSet(false, true)) return
        try { server.close() } catch (_: Exception) { }
        try { acceptedSocket?.close() } catch (_: Exception) { }
        transferPayload.fill(0)
    }

    companion object {
        const val MAX_PAYLOAD_BYTES = 32 * 1024 * 1024
        const val MAX_RESPONSE_BYTES = 64 * 1024 * 1024
        private const val MAX_AUTH_ATTEMPTS = 3
        private const val AUTH_TIMEOUT_MS = 3_000

        /**
         * argv: port, token, followed by the exact child argv to execute.
         * The child receives the transferred bytes on stdin. Its stdout/stderr are
         * returned in a length-prefixed JSON envelope. No shell is involved.
         */
        const val PYTHON_CLIENT_CODE = """import json,socket,struct,subprocess,sys
def recv_exact(sock, size):
    chunks = bytearray()
    while len(chunks) < size:
        part = sock.recv(size - len(chunks))
        if not part:
            raise EOFError("socket closed during transfer")
        chunks.extend(part)
    return bytes(chunks)
with socket.create_connection(("127.0.0.1", int(sys.argv[1])), timeout=10) as sock:
    sock.settimeout(620)
    sock.sendall((sys.argv[2] + "\n").encode("ascii"))
    size = struct.unpack("!I", recv_exact(sock, 4))[0]
    if size > 33554432:
        raise ValueError("incoming payload too large")
    payload = recv_exact(sock, size)
    try:
        child = subprocess.run(sys.argv[3:], input=payload, stdout=subprocess.PIPE, stderr=subprocess.PIPE)
        envelope = {
            "exit_code": child.returncode,
            "stdout": child.stdout.decode("utf-8", "replace"),
            "stderr": child.stderr.decode("utf-8", "replace")
        }
    except Exception as error:
        envelope = {"exit_code": 127, "stdout": "", "stderr": str(error)[:4000]}
    encoded = json.dumps(envelope, ensure_ascii=False).encode("utf-8")
    if len(encoded) > 67108864:
        encoded = json.dumps({"exit_code": 125, "stdout": "", "stderr": "command output exceeded transport limit"}).encode("utf-8")
    sock.sendall(struct.pack("!I", len(encoded)) + encoded)
"""
    }
}
