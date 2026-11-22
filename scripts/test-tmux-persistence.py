import base64
import json
import os
import select
import shutil
import socket
import subprocess
import sys
import tempfile
import time
import uuid

SERVER = "app/src/main/assets/termux-local-bridge.py"
TOKEN = "b" * 64
TMUX = shutil.which("tmux") or os.path.join(os.environ.get("PREFIX", ""), "bin", "tmux")
NAME = "tbx_test_" + uuid.uuid4().hex[:12]
UNOWNED_NAME = "tbx_unowned_" + uuid.uuid4().hex[:12]


class Client:
    def __init__(self, port):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=3)
        self.sock.settimeout(None)
        self.buffer = bytearray()
        self.send({"token": TOKEN})
        assert self.recv().get("status") == "AUTH_OK"

    def send(self, value):
        self.sock.sendall(json.dumps(value).encode() + b"\n")

    def recv(self, timeout=8):
        end = time.time() + timeout
        while time.time() < end:
            index = self.buffer.find(b"\n")
            if index >= 0:
                raw = bytes(self.buffer[:index])
                del self.buffer[:index + 1]
                if raw:
                    return json.loads(raw)
            ready, _, _ = select.select(
                [self.sock], [], [], max(0, end - time.time())
            )
            if not ready:
                break
            chunk = self.sock.recv(16384)
            if not chunk:
                raise RuntimeError("socket disconnected")
            self.buffer.extend(chunk)
        raise TimeoutError("bridge response timeout")

    def wait_status(self, status):
        end = time.time() + 8
        while time.time() < end:
            item = self.recv(max(0.2, end - time.time()))
            if item.get("status") == "ERROR":
                raise RuntimeError(item)
            if item.get("status") == status:
                return item
        raise TimeoutError("missing status: " + status)

    def output_until(self, marker):
        seen = bytearray()
        end = time.time() + 10
        while time.time() < end:
            item = self.recv(max(0.2, end - time.time()))
            # The bridge emits terminal-rendered PTY output and a separate
            # capture stream from tmux pipe-pane. Tests must observe both:
            # capture events are the reliable shell-output channel used by
            # the app's command/capture tracking.
            if item.get("event") in ("output", "capture"):
                seen.extend(base64.b64decode(item["data"]))
                if marker in seen.replace(b"\r\n", b"\n"):
                    return bytes(seen)
        raise AssertionError("missing output marker: " + repr(marker))

    def list_owned(self):
        self.send({"action": "list_owned"})
        item = self.recv()
        assert item.get("status") == "OWNED_SESSIONS", item
        return item.get("sessions", [])

    def create(self, cwd, restore_only=False):
        self.send({
            "action": "create",
            "cwd": cwd,
            "rows": 24,
            "cols": 80,
            "profile": False,
            "persistent_name": NAME,
            "restore_only": restore_only,
        })
        item = self.wait_status("CREATED")
        assert item.get("persistent") is True, item
        self.sid = item["session"]
        self.pid = item["pid"]
        ready = ("TBX_READY_" + self.sid).encode()
        self.send({
            "action": "input",
            "session": self.sid,
            "data": base64.b64encode(
                ("stty -echo; printf '%s\\n' '" +
                 ready.decode() + "'\n").encode()
            ).decode(),
        })
        self.replayed_output = self.output_until(ready)
        return item

    def command(self, command, marker):
        payload = (command + "; printf '%s\\n' '" + marker + "'\n").encode()
        self.send({
            "action": "input",
            "session": self.sid,
            "data": base64.b64encode(payload).decode(),
        })
        return self.output_until((marker + "\n").encode())


def wait_pid_gone(pid):
    end = time.time() + 6
    while time.time() < end:
        try:
            os.kill(pid, 0)
        except ProcessLookupError:
            return
        time.sleep(0.1)
    raise AssertionError("PTY client process did not terminate")

def tmux_snapshot(target):
    return subprocess.run(
        [TMUX, "capture-pane", "-p", "-e", "-S", "-", "-t", target],
        stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
        stderr=subprocess.PIPE, timeout=5
    )

def saved_capture_pane():
    result = subprocess.run(
        [TMUX, "show-options", "-qv", "-t", NAME,
         "@termux_toolbox_capture_pane"],
        stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
        stderr=subprocess.PIPE, text=True, timeout=5
    )
    pane_id = result.stdout.strip()
    if result.returncode != 0 or not pane_id.startswith("%") or not pane_id[1:].isdigit():
        raise AssertionError(
            "invalid Toolbox capture pane: exit=" + str(result.returncode) +
            " value=" + repr(pane_id) +
            " stderr=" + repr(result.stderr)
        )
    return pane_id



def recovery_diagnostics(stage, received=b""):
    pane = subprocess.run(
        [TMUX, "show-options", "-qv", "-t", NAME,
         "@termux_toolbox_capture_pane"],
        stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
        stderr=subprocess.PIPE, text=True, timeout=5
    )
    history = subprocess.run(
        [TMUX, "show-options", "-gv", "history-limit"],
        stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
        stderr=subprocess.PIPE, text=True, timeout=5
    )
    saved_pane = pane.stdout.strip()
    direct = tmux_snapshot(saved_pane if saved_pane else "=" + NAME)
    print("RECOVERY_DIAGNOSTIC_STAGE=" + stage)
    print("RECOVERY_SAVED_PANE=" + repr(saved_pane))
    print("RECOVERY_HISTORY_LIMIT=" + repr(history.stdout.strip()))
    print("RECOVERY_DIRECT_CAPTURE_EXIT=" + str(direct.returncode))
    print("RECOVERY_DIRECT_CAPTURE_BYTES=" + str(len(direct.stdout)))
    print("RECOVERY_DIRECT_HAS_FIRST=" + str(b"FIRST_VALUE_SET" in direct.stdout))
    print("RECOVERY_DIRECT_TAIL=" + repr(
        direct.stdout[-1200:].decode("utf-8", "replace")
    ))
    print("RECOVERY_RECEIVED_BYTES=" + str(len(received)))
    print("RECOVERY_RECEIVED_HAS_FIRST=" + str(b"FIRST_VALUE_SET" in received))
    print("RECOVERY_RECEIVED_TAIL=" + repr(
        received[-1200:].decode("utf-8", "replace")
    ))


assert os.path.isfile(TMUX), "tmux is not installed"
probe = socket.socket()
probe.bind(("127.0.0.1", 0))
port = probe.getsockname()[1]
probe.close()

proc = subprocess.Popen(
    [sys.executable, SERVER, "--host", "127.0.0.1",
     "--port", str(port), "--token", TOKEN],
    stdin=subprocess.DEVNULL,
    stdout=subprocess.PIPE,
    stderr=subprocess.STDOUT,
    text=True,
)
first = second = None
created = False
unowned_created = False

try:
    subprocess.run([TMUX, "new-session", "-d", "-s", UNOWNED_NAME], check=True,
                   stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5)
    unowned_created = True
    for _ in range(60):
        try:
            first = Client(port)
            break
        except OSError:
            if proc.poll() is not None:
                raise RuntimeError("bridge failed: " + (proc.stdout.read() or ""))
            time.sleep(0.1)
    assert first is not None, "bridge startup timeout"

    # restore_only must reject both unowned and missing sessions without
    # creating, attaching to, or deleting either target.
    first.send({
        "action": "create", "cwd": os.path.expanduser("~"),
        "rows": 24, "cols": 80, "profile": False,
        "persistent_name": UNOWNED_NAME, "restore_only": True,
    })
    unowned_restore = first.recv()
    assert unowned_restore.get("status") == "ERROR", unowned_restore
    assert "not owned by Termux Toolbox" in unowned_restore.get("message", ""), unowned_restore
    unowned_check = subprocess.run(
        [TMUX, "has-session", "-t", "=" + UNOWNED_NAME],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5
    )
    assert unowned_check.returncode == 0, "restore_only altered an unowned session"
    print("RESTORE_ONLY_REFUSES_UNOWNED_SESSION_OK")

    missing_name = "tbx_missing_" + uuid.uuid4().hex[:10]
    first.send({
        "action": "create", "cwd": os.path.expanduser("~"),
        "rows": 24, "cols": 80, "profile": False,
        "persistent_name": missing_name, "restore_only": True,
    })
    missing_restore = first.recv()
    assert missing_restore.get("status") == "ERROR", missing_restore
    assert "restore refused" in missing_restore.get("message", ""), missing_restore
    missing_check = subprocess.run(
        [TMUX, "has-session", "-t", "=" + missing_name],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=5
    )
    assert missing_check.returncode != 0, "restore_only created a replacement session"
    print("RESTORE_ONLY_REFUSES_MISSING_SESSION_OK")

    first.create(os.path.expanduser("~"))
    created = True
    first.command("export TBX_PERSIST_VALUE=survived_disconnect",
                  "FIRST_VALUE_SET")
    # pipe-pane capture and tmux's pane grid are asynchronous. Wait until
    # the pane itself contains the marker before disconnecting the PTY.
    capture_pane = saved_capture_pane()
    direct_before = None
    for _ in range(40):
        direct_before = tmux_snapshot(capture_pane)
        if direct_before.returncode == 0 and b"FIRST_VALUE_SET" in direct_before.stdout:
            break
        time.sleep(0.1)
    if direct_before is None or b"FIRST_VALUE_SET" not in direct_before.stdout:
        recovery_diagnostics("before-disconnect")
        raise AssertionError("FIRST_VALUE_SET never reached tmux pane history")
    old_pid = first.pid

    first.sock.close()
    first.sock = None
    wait_pid_gone(old_pid)
    print("TMUX_SESSION_SURVIVED_PTY_DISCONNECT")

    second = Client(port)
    discovered = second.list_owned()
    assert any(item.get("name") == NAME for item in discovered), discovered
    assert not any(item.get("name") == UNOWNED_NAME for item in discovered), discovered
    assert all(item.get("name", "").startswith("tbx_") for item in discovered), discovered
    print("TOOLBOX_OWNED_SESSION_DISCOVERY_OK")
    second.create(os.path.expanduser("~"), restore_only=True)
    result = second.command(
        'printf "%s" "$TBX_PERSIST_VALUE"',
        "RESTORE_CHECK_DONE",
    )
    assert b"survived_disconnect" in result, repr(result[-500:])
    if b"FIRST_VALUE_SET" not in second.replayed_output:
        recovery_diagnostics("after-reattach", second.replayed_output)
        raise AssertionError(
            "tmux pane history contained FIRST_VALUE_SET before detach, "
            "but bridge replay did not deliver it"
        )
    print("TMUX_SHELL_STATE_RESTORED_OK")
    print("TMUX_SCROLLBACK_REPLAY_OK")

    second.sock.close()
    second.sock = None
    second = None
    print("TMUX_PERSISTENCE_TEST_OK")

finally:
    for client in (first, second):
        if client is not None and getattr(client, "sock", None):
            try:
                client.sock.close()
            except OSError:
                pass

    # Always probe both unique test names: create() may fail after tmux
    # session creation but before returning to the caller.
    for test_name in (NAME, UNOWNED_NAME):
        exists = subprocess.run(
            [TMUX, "has-session", "-t", "=" + test_name],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            timeout=5,
        )
        if exists.returncode == 0:
            subprocess.run(
                [TMUX, "kill-session", "-t", "=" + test_name],
                stdout=subprocess.DEVNULL,
                stderr=subprocess.DEVNULL,
                timeout=5,
            )

    if proc.poll() is None:
        proc.terminate()
    try:
        proc.wait(timeout=4)
    except subprocess.TimeoutExpired:
        proc.kill()
        proc.wait(timeout=3)
