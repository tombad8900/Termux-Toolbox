package com.tombad8900.termuxtoolbox

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPOutputStream

/**
 * Boots the Termux-side loopback service through the existing RUN_COMMAND
 * gateway and verifies that this Android process can authenticate and exchange
 * a request over 127.0.0.1. RUN_COMMAND remains the bootstrap/command channel.
 */
data class TermuxBridgeEndpoint(val port: Int, val token: String)

class TermuxLocalBridgeClient(
    private val context: Context,
    private val commandClient: TermuxCommandClient
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    fun startAndPing(callback: (String) -> Unit) {
        startAndGetEndpoint { endpoint, error ->
            if (endpoint == null) callback(error ?: "تعذر تشغيل الجسر المحلي")
            else callback("نجح اتصال التطبيق بخدمة Termux المحلية: PONG (127.0.0.1:" + endpoint.port + ")")
        }
    }

    fun startAndGetEndpoint(callback: (TermuxBridgeEndpoint?, String?) -> Unit) {
        val payload = try {
            context.assets.open("termux-local-bridge.py").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            callback(null, "تعذر قراءة ملف خدمة الجسر: " + (e.message ?: "خطأ غير معروف"))
            return
        }
        val compressed = try {
            val output = ByteArrayOutputStream()
            GZIPOutputStream(output).use { it.write(payload.toByteArray(StandardCharsets.UTF_8)) }
            Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            callback(null, "تعذر تجهيز خدمة الجسر: " + (e.message ?: "خطأ غير معروف"))
            return
        }
        val command = TermuxCommand(
            executablePath = TermuxCommand.TERMUX_PREFIX + "/bin/python",
            // Termux RUN_COMMAND rejects any single argv item over 8192 chars.
            // Keep each Base64 chunk below that limit and reassemble in Python.
            arguments = listOf("-c", BOOTSTRAP_SCRIPT) + compressed.chunked(7000),
            workingDirectory = TermuxCommand.TERMUX_HOME,
            commandLabel = "تشغيل خدمة الجسر المحلي",
            timeoutMs = 45_000L
        )
        commandClient.execute(command) { result ->
            if (!result.isSuccess) {
                val detail = result.errorMessage.ifBlank { result.stderr }.ifBlank {
                    "حالة التنفيذ: " + result.state + "، رمز الخروج: " + result.exitCode
                }
                callback(null, "فشل تشغيل خدمة Termux المحلية: " + detail)
                return@execute
            }
            val endpointLine = result.stdout.lineSequence().firstOrNull {
                it.startsWith("TBX_BRIDGE_ENDPOINT=")
            }
            if (endpointLine == null) {
                callback(null, "بدأ أمر الإعداد دون إرجاع بيانات الاتصال. المخرجات: " +
                    result.stdout.takeLast(500))
                return@execute
            }
            val endpointJson = try {
                JSONObject(endpointLine.substringAfter("="))
            } catch (e: Exception) {
                callback(null, "بيانات اتصال الخدمة غير صالحة: " + (e.message ?: "خطأ JSON"))
                return@execute
            }
            val port = endpointJson.optInt("port", -1)
            val token = endpointJson.optString("token", "")
            if (port !in 1024..65535 || !token.matches(Regex("[0-9a-f]{64}"))) {
                callback(null, "الخدمة أعادت منفذًا أو رمز اتصال غير صالح.")
                return@execute
            }
            Thread({
                try {
                    verifyLocalConnection(port, token)
                    val ready = TermuxBridgeEndpoint(port, token)
                    mainHandler.post { callback(ready, null) }
                } catch (e: Exception) {
                    val message = "الخدمة بدأت، لكن اتصال التطبيق بها فشل: " +
                        (e.message ?: e.javaClass.simpleName)
                    mainHandler.post { callback(null, message) }
                }
            }, "TermuxLocalBridgeProbe").apply { isDaemon = true; start() }
        }
    }

    private fun verifyLocalConnection(port: Int, token: String) {
        Socket().use { socket ->
            socket.connect(InetSocketAddress("127.0.0.1", port), 4_000)
            socket.soTimeout = 4_000
            val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8))

            writer.write(JSONObject().put("token", token).toString())
            writer.newLine()
            writer.flush()
            val auth = reader.readLine() ?: error("لم يصل رد المصادقة")
            check(JSONObject(auth).optString("status") == "AUTH_OK") { "رفضت الخدمة رمز الاتصال" }

            writer.write(JSONObject().put("action", "ping").toString())
            writer.newLine()
            writer.flush()
            val response = reader.readLine() ?: error("لم يصل رد PING")
            val pong = JSONObject(response)
            check(pong.optString("status") == "PONG" && pong.optInt("protocol", -1) == 2) {
                "رد الخدمة أو إصدار بروتوكولها غير متوافق"
            }
        }
    }

    private companion object {
        val BOOTSTRAP_SCRIPT = """
import base64, gzip, hashlib, json, os, pathlib, secrets, signal, socket, subprocess, sys, time
root = pathlib.Path.home() / ".cache" / "termux-toolbox"
root.mkdir(parents=True, exist_ok=True)
server = root / "local-bridge.py"
state = root / "local-bridge.json"
log_path = root / "local-bridge.log"
payload = gzip.decompress(base64.b64decode("".join(sys.argv[1:])))
server_sha256 = hashlib.sha256(payload).hexdigest()
temporary = root / ".local-bridge.py.tmp"
temporary.write_bytes(payload)
os.chmod(str(temporary), 0o600)
temporary.replace(server)
os.chmod(str(server), 0o600)

def read_line(sock):
    data = bytearray()
    while len(data) < 4096:
        part = sock.recv(1)
        if not part:
            raise RuntimeError("connection closed")
        if part == b"\n":
            return bytes(data)
        data.extend(part)
    raise RuntimeError("response too long")

def probe(port, token):
    try:
        with socket.create_connection(("127.0.0.1", int(port)), timeout=1.5) as sock:
            sock.settimeout(2)
            sock.sendall((json.dumps({"token": token}) + "\n").encode())
            auth = json.loads(read_line(sock).decode())
            if auth.get("status") != "AUTH_OK":
                return False
            sock.sendall((json.dumps({"action": "ping"}) + "\n").encode())
            pong = json.loads(read_line(sock).decode())
            return pong.get("status") == "PONG" and pong.get("protocol") == 2
    except Exception:
        return False

if state.exists():
    try:
        current = json.loads(state.read_text())
        if probe(current["port"], current["token"]):
            if current.get("server_sha256") == server_sha256:
                print("TBX_BRIDGE_ENDPOINT=" + json.dumps(current, separators=(",", ":")))
                raise SystemExit(0)
            # Restart only the recorded process when its command line proves
            # it is this bridge instance; tmux sessions are owned separately.
            pid = int(current.get("pid", 0))
            cmdline_path = pathlib.Path("/proc") / str(pid) / "cmdline"
            cmdline = cmdline_path.read_bytes().replace(b"\x00", b" ").decode(errors="replace") if pid > 1 and cmdline_path.exists() else ""
            if str(server) in cmdline and str(current["port"]) in cmdline:
                try:
                    os.kill(pid, signal.SIGTERM)
                except ProcessLookupError:
                    pass
                for _ in range(30):
                    if not probe(current["port"], current["token"]):
                        break
                    time.sleep(0.1)
    except SystemExit:
        raise
    except Exception:
        pass

with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as probe_socket:
    probe_socket.bind(("127.0.0.1", 0))
    port = probe_socket.getsockname()[1]
token = secrets.token_hex(32)
with log_path.open("ab") as log_file:
    process = subprocess.Popen(
        [sys.executable, str(server), "--host", "127.0.0.1", "--port", str(port), "--token", token],
        stdin=subprocess.DEVNULL, stdout=log_file, stderr=subprocess.STDOUT,
        start_new_session=True, close_fds=True
    )
endpoint = {"port": port, "token": token, "pid": process.pid, "server_sha256": server_sha256}
for _ in range(70):
    if process.poll() is not None:
        tail = log_path.read_text(errors="replace")[-1200:] if log_path.exists() else ""
        raise SystemExit("LOCAL_BRIDGE_EXITED: " + tail)
    if probe(port, token):
        temp_state = root / ".local-bridge.json.tmp"
        temp_state.write_text(json.dumps(endpoint))
        os.chmod(str(temp_state), 0o600)
        temp_state.replace(state)
        os.chmod(str(state), 0o600)
        print("TBX_BRIDGE_ENDPOINT=" + json.dumps(endpoint, separators=(",", ":")))
        raise SystemExit(0)
    time.sleep(0.15)
try:
    process.terminate()
except Exception:
    pass
tail = log_path.read_text(errors="replace")[-1200:] if log_path.exists() else ""
raise SystemExit("LOCAL_BRIDGE_START_TIMEOUT: " + tail)
        """.trimIndent()
    }
}
