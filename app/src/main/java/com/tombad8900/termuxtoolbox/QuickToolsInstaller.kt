package com.tombad8900.termuxtoolbox

import android.content.Context
import android.content.Intent

class QuickToolsInstaller(
    private val context: Context,
    private val commandClient: TermuxCommandClient
) {
    fun install(callback: (TermuxCommandResult) -> Unit) {
        val transfer = QuickToolsBundleProvider.createBundle(context)
        val uri = transfer.uri.toString()
        val archive = TermuxCommand.TERMUX_HOME + "/.cache/quicktools-" + transfer.id + ".zip"
        val destination = TermuxCommand.TERMUX_HOME + "/.local/share/termux-toolbox/quick-tools"
        val shell = """
            set -eu
            mkdir -p "${TermuxCommand.TERMUX_HOME}/.cache"
            trap 'rm -f "$archive"' EXIT
            /system/bin/content read --uri '$uri' > "$archive"
            python - "$archive" "$destination" <<'PY'
            import hashlib, json, os, shutil, sys, uuid, zipfile
            archive, base = sys.argv[1], sys.argv[2]
            tools = os.path.join(base, "tools")
            builtin = os.path.join(tools, "builtin")
            user = os.path.join(tools, "user")
            stage = os.path.join(tools, ".builtin-stage-" + uuid.uuid4().hex)
            backup = os.path.join(tools, ".builtin-backup-" + uuid.uuid4().hex)
            moved = False
            try:
                os.makedirs(tools, mode=0o700, exist_ok=True)
                os.makedirs(user, mode=0o700, exist_ok=True)
                os.chmod(tools, 0o700)
                os.chmod(user, 0o700)
                with zipfile.ZipFile(archive, "r") as z:
                    allowed = {"manifest.json", "quicktools.py"}
                    infos = z.infolist()
                    if len(infos) != 2 or {i.filename for i in infos} != allowed:
                        raise ValueError("Unexpected bundle contents")
                    manifest = json.loads(z.read("manifest.json").decode("utf-8"))
                    expected = "0bfd44f28063a3f37c6ff3e6d6c82424e8a4920348ab1c73126334ea8951cb0f"
                    if manifest.get("version") != 1 or manifest.get("files") != {"quicktools.py": expected}:
                        raise ValueError("Bundle manifest mismatch")
                    data = z.read("quicktools.py")
                    if hashlib.sha256(data).hexdigest() != expected:
                        raise ValueError("Bundle hash mismatch")
                    os.mkdir(stage, 0o700)
                    with open(os.path.join(stage, "quicktools.py"), "xb") as f:
                        f.write(data)
                    os.chmod(os.path.join(stage, "quicktools.py"), 0o600)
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
                print("QUICKTOOLS_INSTALL_OK")
            finally:
                if os.path.isdir(stage):
                    shutil.rmtree(stage, ignore_errors=True)
                if moved and os.path.isdir(backup) and not os.path.exists(builtin):
                    os.replace(backup, builtin)
            PY
        """.trimIndent()
        commandClient.execute(
            TermuxCommand(
                executablePath = TermuxCommand.TERMUX_PREFIX + "/bin/bash",
                arguments = listOf("-lc", shell),
                workingDirectory = TermuxCommand.TERMUX_HOME,
                commandLabel = "تثبيت الأدوات السريعة",
                timeoutMs = 60_000L
            )
        ) { result ->
            context.revokeUriPermission(transfer.uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            QuickToolsBundleProvider.removeBundle(transfer.id)
            callback(result)
        }
    }
}
