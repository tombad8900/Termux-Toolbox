package com.tombad8900.termuxtoolbox

import android.content.Context
import android.content.Intent

class QuickToolsInstaller(
    private val context: Context,
    private val commandClient: TermuxCommandClient
) {
    fun install(callback: (TermuxCommandResult) -> Unit) {
        val transfer = QuickToolsBundleProvider.createBundle(context)
        val shell = """
            set -eu
            export PATH="/system/bin:${'$'}PATH"
            mkdir -p "${TermuxCommand.TERMUX_HOME}/.cache"
            trap 'rm -f '${TermuxCommand.TERMUX_HOME}/.cache/quicktools-${transfer.id}.zip'' EXIT
            /system/bin/content read --uri '${transfer.uri}' > '${TermuxCommand.TERMUX_HOME}/.cache/quicktools-${transfer.id}.zip'
            python - '${TermuxCommand.TERMUX_HOME}/.cache/quicktools-${transfer.id}.zip' '${TermuxCommand.TERMUX_HOME}/.local/share/termux-toolbox/quick-tools' <<'PY'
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
                    infos = z.infolist()
                    names = {item.filename for item in infos}
                    if len(names) != len(infos) or "manifest.json" not in names:
                        raise ValueError("Unexpected bundle contents")
                    manifest = json.loads(z.read("manifest.json").decode("utf-8"))
                    files = manifest.get("files")
                    if manifest.get("version") != 4 or not isinstance(files, dict) or not files:
                        raise ValueError("Bundle manifest mismatch")
                    if names != set(files) | {"manifest.json"}:
                        raise ValueError("Bundle file list mismatch")
                    os.mkdir(stage, 0o700)
                    for name, expected in files.items():
                        if not isinstance(name, str) or not name.endswith(".py") or "/" in name or "\\" in name:
                            raise ValueError("Unsafe bundle filename")
                        if not isinstance(expected, str) or len(expected) != 64:
                            raise ValueError("Invalid file hash")
                        data = z.read(name)
                        if hashlib.sha256(data).hexdigest() != expected:
                            raise ValueError("Bundle hash mismatch: " + name)
                        target = os.path.join(stage, name)
                        with open(target, "xb") as f:
                            f.write(data)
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
}PATH"
            mkdir -p "${TermuxCommand.TERMUX_HOME}/.cache"
            trap 'rm -f '${TermuxCommand.TERMUX_HOME}/.cache/quicktools-${transfer.id}.zip'' EXIT
            /system/bin/content read --uri '${transfer.uri}' > '${TermuxCommand.TERMUX_HOME}/.cache/quicktools-${transfer.id}.zip'
            python - '${TermuxCommand.TERMUX_HOME}/.cache/quicktools-${transfer.id}.zip' '${TermuxCommand.TERMUX_HOME}/.local/share/termux-toolbox/quick-tools' <<'PY'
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
                    infos = z.infolist()
                    names = {item.filename for item in infos}
                    if len(names) != len(infos) or "manifest.json" not in names:
                        raise ValueError("Unexpected bundle contents")
                    manifest = json.loads(z.read("manifest.json").decode("utf-8"))
                    files = manifest.get("files")
                    if manifest.get("version") != 4 or not isinstance(files, dict) or not files:
                        raise ValueError("Bundle manifest mismatch")
                    if names != set(files) | {"manifest.json"}:
                        raise ValueError("Bundle file list mismatch")
                    os.mkdir(stage, 0o700)
                    for name, expected in files.items():
                        if not isinstance(name, str) or not name.endswith(".py") or "/" in name or "\\" in name:
                            raise ValueError("Unsafe bundle filename")
                        if not isinstance(expected, str) or len(expected) != 64:
                            raise ValueError("Invalid file hash")
                        data = z.read(name)
                        if hashlib.sha256(data).hexdigest() != expected:
                            raise ValueError("Bundle hash mismatch: " + name)
                        target = os.path.join(stage, name)
                        with open(target, "xb") as f:
                            f.write(data)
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
