package com.tombad8900.termuxtoolbox

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject

class QuickToolsInstaller(
    private val context: Context,
    private val commandClient: TermuxCommandClient
) {
    fun install(callback: (TermuxCommandResult) -> Unit) {
        val archive = try {
            QuickToolsBundleArchive.build(context)
        } catch (error: Exception) {
            callback(TermuxCommandResult(
                requestId = -1,
                state = TermuxCommandState.COMMAND_FAILED,
                errorMessage = error.message ?: "تعذر تجهيز حزمة الأدوات."
            ))
            return
        }

        val transfer = try {
            QuickToolsSocketTransfer(archive, 60_000L)
        } catch (error: Exception) {
            archive.fill(0)
            callback(TermuxCommandResult(
                requestId = -1,
                state = TermuxCommandState.COMMAND_FAILED,
                errorMessage = error.message ?: "تعذر إنشاء قناة النقل المحلية."
            ))
            return
        }
        archive.fill(0)

        val python = TermuxCommand.TERMUX_PREFIX + "/bin/python"
        val arguments = listOf(
            "-c",
            QuickToolsSocketTransfer.PYTHON_CLIENT_CODE,
            transfer.port.toString(),
            transfer.token,
            python,
            "-c",
            INSTALL_SCRIPT
        )
        commandClient.execute(
            TermuxCommand(
                executablePath = python,
                arguments = arguments,
                workingDirectory = TermuxCommand.TERMUX_HOME,
                commandLabel = "تثبيت الأدوات السريعة",
                timeoutMs = 60_000L
            )
        ) { commandResult ->
            Thread({
                val packet = transfer.awaitResponse(if (commandResult.isSuccess) 15_000L else 2_000L)
                val finalResult = buildResult(commandResult, packet, transfer.failureReason)
                transfer.close()
                Handler(Looper.getMainLooper()).post { callback(finalResult) }
            }, "quicktools-install-result").start()
        }
    }

    private fun buildResult(
        command: TermuxCommandResult,
        packet: ByteArray?,
        transferError: String?
    ): TermuxCommandResult {
        if (packet == null) {
            return TermuxCommandResult(
                requestId = command.requestId,
                state = if (command.isSuccess) TermuxCommandState.COMMAND_FAILED else command.state,
                stdout = command.stdout,
                stderr = command.stderr,
                exitCode = command.exitCode,
                termuxErrorCode = command.termuxErrorCode,
                errorMessage = transferError ?: command.errorMessage.ifBlank { "لم تصل نتيجة تثبيت الحزمة." }
            )
        }

        val envelope = runCatching { JSONObject(String(packet, Charsets.UTF_8)) }.getOrNull()
        if (envelope == null) {
            return TermuxCommandResult(
                requestId = command.requestId,
                state = TermuxCommandState.COMMAND_FAILED,
                stderr = "استجابة تثبيت الحزمة غير صالحة.",
                errorMessage = "تعذر تحليل نتيجة التثبيت."
            )
        }

        val stdout = envelope.optString("stdout")
        val stderr = envelope.optString("stderr")
        val exitCode = envelope.optInt("exit_code", 127)
        val install = runCatching { JSONObject(stdout.trim()) }.getOrNull()
        val success = command.isSuccess && exitCode == 0 && install?.optBoolean("ok", false) == true
        val message = if (success) "" else
            install?.optString("message")?.takeIf { it.isNotBlank() }
                ?: stderr.takeIf { it.isNotBlank() }
                ?: command.errorMessage.ifBlank { transferError ?: "فشل تثبيت حزمة الأدوات." }

        return TermuxCommandResult(
            requestId = command.requestId,
            state = if (success) TermuxCommandState.SUCCESS else TermuxCommandState.COMMAND_FAILED,
            stdout = stdout,
            stderr = stderr,
            exitCode = exitCode,
            termuxErrorCode = command.termuxErrorCode,
            errorMessage = message
        )
    }

    companion object {
        private const val INSTALL_SCRIPT = """import hashlib,io,json,os,re,shutil,sys,uuid,zipfile
def install():
    payload = sys.stdin.buffer.read()
    if not payload or len(payload) > 33554432:
        raise ValueError("Invalid bundle size")
    with zipfile.ZipFile(io.BytesIO(payload), "r") as archive:
        infos = archive.infolist()
        names = [item.filename for item in infos]
        if len(names) != len(set(names)) or "manifest.json" not in names:
            raise ValueError("Unexpected bundle contents")
        manifest = json.loads(archive.read("manifest.json").decode("utf-8"))
        files = manifest.get("files")
        if manifest.get("version") != 6 or not isinstance(files, dict) or not files:
            raise ValueError("Bundle manifest mismatch")
        if set(names) != set(files) | {"manifest.json"}:
            raise ValueError("Bundle file list mismatch")
        tools = os.path.join(os.path.expanduser("~"), ".local/share/termux-toolbox/quick-tools/tools")
        builtin = os.path.join(tools, "builtin")
        user = os.path.join(tools, "user")
        stage = os.path.join(tools, ".builtin-stage-" + uuid.uuid4().hex)
        backup = os.path.join(tools, ".builtin-backup-" + uuid.uuid4().hex)
        moved = False
        try:
            os.makedirs(tools, mode=0o700, exist_ok=True)
            if os.path.islink(tools) or os.path.islink(user) or os.path.islink(builtin):
                raise ValueError("Unsafe Quick Tools directory")
            os.makedirs(user, mode=0o700, exist_ok=True)
            os.chmod(tools, 0o700)
            os.chmod(user, 0o700)
            if os.path.lexists(builtin) and not os.path.isdir(builtin):
                raise ValueError("Built-in tools path is not a directory")
            os.mkdir(stage, 0o700)
            for name, expected in files.items():
                if not isinstance(name, str) or not re.fullmatch(r"[a-z][a-z0-9_]*\.py", name):
                    raise ValueError("Unsafe bundle filename")
                if not isinstance(expected, str) or not re.fullmatch(r"[0-9a-f]{64}", expected):
                    raise ValueError("Invalid file hash")
                data = archive.read(name)
                if hashlib.sha256(data).hexdigest() != expected:
                    raise ValueError("Bundle hash mismatch: " + name)
                target = os.path.join(stage, name)
                with open(target, "xb") as stream:
                    stream.write(data)
                os.chmod(target, 0o600)
            if os.path.exists(builtin):
                os.replace(builtin, backup)
                moved = True
            try:
                os.replace(stage, builtin)
            except Exception:
                if moved and not os.path.exists(builtin):
                    os.replace(backup, builtin)
                    moved = False
                raise
            if moved:
                shutil.rmtree(backup)
                moved = False
        finally:
            if os.path.isdir(stage):
                shutil.rmtree(stage, ignore_errors=True)
            if moved and os.path.isdir(backup) and not os.path.exists(builtin):
                os.replace(backup, builtin)
    return True
try:
    install()
    print(json.dumps({"ok": True, "message": "QUICKTOOLS_INSTALL_OK"}, ensure_ascii=False))
except Exception as error:
    print(json.dumps({"ok": False, "message": str(error)[:300]}, ensure_ascii=False))
    raise SystemExit(1)
"""
    }
}
