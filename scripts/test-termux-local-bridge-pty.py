import base64
import json
import os
import select
import shutil
import signal
import socket
import subprocess
import sys
import tempfile
import time

SERVER = "app/src/main/assets/termux-local-bridge.py"
TOKEN = "a" * 64


class Client:
    def __init__(self, port, token=TOKEN):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=3)
        self.sock.settimeout(None)
        self.buffer = bytearray()
        self.send({"token": token})
        auth = self.recv(4)
        assert auth.get("status") == "AUTH_OK", auth

    def send(self, value):
        self.sock.sendall(json.dumps(value, separators=(",", ":")).encode() + b"\n")

    def recv(self, timeout=6):
        end = time.time() + timeout
        while time.time() < end:
            index = self.buffer.find(b"\n")
            if index >= 0:
                raw = bytes(self.buffer[:index])
                del self.buffer[:index + 1]
                if raw:
                    return json.loads(raw.decode())
                continue
            ready, _, _ = select.select([self.sock], [], [], max(0, end - time.time()))
            if not ready:
                break
            chunk = self.sock.recv(16384)
            if not chunk:
                raise RuntimeError("server closed socket")
            self.buffer.extend(chunk)
        raise TimeoutError("frame response timeout")

    def wait_output(self, needle, timeout=8):
        end = time.time() + timeout
        seen = bytearray()
        while time.time() < end:
            item = self.recv(max(0.2, end - time.time()))
            if item.get("event") == "output":
                seen.extend(base64.b64decode(item["data"]))
            if needle in bytes(seen).replace(b"\r\n", b"\n"):
                return bytes(seen)
        raise AssertionError("missing " + repr(needle) + " in " + repr(bytes(seen[-1200:])))

    def wait_status(self, expected, timeout=8):
        end = time.time() + timeout
        while time.time() < end:
            item = self.recv(max(0.2, end - time.time()))
            if item.get("status") == expected:
                return item
            if item.get("status") == "ERROR":
                raise AssertionError("server error: " + repr(item))
        raise TimeoutError("missing status " + expected)

    def create(self, cwd, name, rows=24, cols=80):
        self.send({"action": "create", "cwd": cwd, "rows": rows, "cols": cols, "profile": False})
        item = self.wait_status("CREATED")
        self.sid = item["session"]
        self.pid = item["pid"]
        prompt = ("__TBX_" + self.sid + "__").encode()
        self.wait_output(prompt)
        self.send({"action": "input", "session": self.sid, "data": base64.b64encode(b"stty -echo\n").decode()})
        self.wait_output(prompt)
        print(name + "_CREATED_AND_PROMPT_READY")
        return item

    def command(self, command, marker, timeout=8):
        payload = (command + "; printf '%s\\n' '" + marker + "'\n").encode()
        self.send({"action": "input", "session": self.sid, "data": base64.b64encode(payload).decode()})
        return self.wait_output((marker + "\n").encode(), timeout)

    def close(self):
        if getattr(self, "sid", None):
            self.send({"action": "close", "session": self.sid})
            self.wait_status("CLOSED")
            self.sid = None
        self.sock.close()


def wait_pid_gone(pid, timeout=4):
    end = time.time() + timeout
    while time.time() < end:
        try:
            os.kill(pid, 0)
        except ProcessLookupError:
            return True
        time.sleep(0.1)
    return False


# Launch through the same interpreter and loopback-only contract as the app.
probe = socket.socket()
probe.bind(("127.0.0.1", 0))
port = probe.getsockname()[1]
probe.close()
proc = subprocess.Popen(
    [sys.executable, SERVER, "--host", "127.0.0.1", "--port", str(port), "--token", TOKEN],
    stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    text=True, bufsize=1
)
clients = []
temp_dir = tempfile.mkdtemp(prefix="termux-toolbox-pty-")
try:
    for _ in range(50):
        try:
            client = Client(port)
            break
        except OSError:
            if proc.poll() is not None:
                raise RuntimeError("server exited: " + (proc.stdout.read() or ""))
            time.sleep(0.1)
    else:
        raise RuntimeError("server startup timeout")
    clients.append(client)
    client.send({"action": "ping"})
    pong = client.wait_status("PONG")
    assert pong.get("protocol") == 2, repr(pong)
    print("BRIDGE_PROTOCOL_VERSION_2_OK")
    print("BRIDGE_AUTH_AND_PING_OK")

    client_a = client
    client_a.create(os.path.expanduser("~"), "PTY_A")
    client_b = Client(port)
    clients.append(client_b)
    client_b.create(temp_dir, "PTY_B", 30, 90)
    print("PTY_TWO_INDEPENDENT_SESSIONS_OK")

    out_a = client_a.command("pwd -P", "A_PWD_DONE")
    out_b = client_b.command("pwd -P", "B_PWD_DONE")
    assert os.path.realpath(os.path.expanduser("~")).encode() in out_a.replace(b"\r\n", b"\n")
    assert os.path.realpath(temp_dir).encode() in out_b.replace(b"\r\n", b"\n")
    assert b"B_PWD_DONE" not in out_a
    assert b"A_PWD_DONE" not in out_b
    print("PTY_SESSION_CWD_AND_OUTPUT_ISOLATION_OK")

    send_a = (b"sleep 0.4; printf ONLY_A; printf '\\n'; printf 'ONLY_A_DONE\\n'\n")
    send_b = (b"sleep 0.1; printf ONLY_B; printf '\\n'; printf 'ONLY_B_DONE\\n'\n")
    client_a.send({"action": "input", "session": client_a.sid, "data": base64.b64encode(send_a).decode()})
    client_b.send({"action": "input", "session": client_b.sid, "data": base64.b64encode(send_b).decode()})
    concurrent_b = client_b.wait_output(b"ONLY_B_DONE\n")
    concurrent_a = client_a.wait_output(b"ONLY_A_DONE\n")
    assert b"ONLY_B" not in concurrent_a and b"ONLY_A" not in concurrent_b
    print("PTY_CONCURRENT_OUTPUT_ISOLATION_OK")

    out = client_b.command("stty size", "SIZE_INITIAL_DONE")
    assert b"30 90" in out.replace(b"\r\n", b"\n"), repr(out[-500:])
    client_b.send({"action": "resize", "session": client_b.sid, "rows": 41, "cols": 117})
    resized = client_b.wait_status("RESIZED")
    out = client_b.command("stty size", "SIZE_RESIZED_DONE")
    assert b"41 117" in out.replace(b"\r\n", b"\n"), repr(out[-500:])
    print("PTY_RESIZE_OK")

    client_a.send({"action": "input", "session": client_a.sid, "data": base64.b64encode(b"sleep 30\n").decode()})
    time.sleep(0.35)
    client_a.send({"action": "input", "session": client_a.sid, "data": base64.b64encode(b"\x03").decode()})
    client_a.wait_output(("__TBX_" + client_a.sid + "__").encode(), 8)
    out = client_a.command("printf AFTER_INTERRUPT", "AFTER_INTERRUPT_DONE")
    assert b"AFTER_INTERRUPT" in out
    print("PTY_CTRL_C_AND_SHELL_RECOVERY_OK")

    pid_a = client_a.pid
    client_a.close()
    assert wait_pid_gone(pid_a), "PTY_A_PROCESS_NOT_TERMINATED"
    out = client_b.command("printf B_STILL_ALIVE", "B_ALIVE_DONE")
    assert b"B_STILL_ALIVE" in out
    print("PTY_SESSION_INDEPENDENT_CLOSE_OK")

    # Disconnect without sending close: the server must reap that PTY child.
    client_c = Client(port)
    clients.append(client_c)
    client_c.create(os.path.expanduser("~"), "PTY_C")
    pid_c = client_c.pid
    client_c.sock.close()
    client_c.sock = None
    client_c.sid = None
    assert wait_pid_gone(pid_c), "PTY_DISCONNECT_DID_NOT_CLEAN_CHILD"
    print("PTY_DISCONNECT_CLEANUP_OK")

    # Reject bad working directories on a fresh authenticated connection.
    client_d = Client(port)
    clients.append(client_d)
    client_d.send({"action": "create", "cwd": "/path/that/does/not/exist", "profile": False})
    end = time.time() + 6
    error = None
    while time.time() < end:
        frame = client_d.recv(max(0.2, end - time.time()))
        if frame.get("status") == "ERROR":
            error = frame
            break
    assert error is not None, "invalid cwd was not rejected"
    assert "working directory" in error.get("message", ""), repr(error)
    print("PTY_INVALID_CWD_REJECTED_OK")

    # Validate graceful service stop on a session-free connection.
    client_d.send({"action": "stop"})
    client_d.wait_status("STOPPED")
    print("BRIDGE_STOP_PROTOCOL_OK")
finally:
    for item in clients:
        try:
            if getattr(item, "sock", None):
                item.sock.close()
        except OSError:
            pass
    try:
        proc.wait(timeout=3)
    except subprocess.TimeoutExpired:
        proc.terminate()
        try:
            proc.wait(timeout=3)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait(timeout=3)
    shutil.rmtree(temp_dir, ignore_errors=True)

