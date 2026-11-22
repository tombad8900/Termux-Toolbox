#!/usr/bin/env python3
"""Exercise the Toolbox tmux pipe-pane capture channel, including session restore."""
import base64
import json
import os
import select
import shutil
import socket
import subprocess
import sys
import time
import uuid

SERVER = "app/src/main/assets/termux-local-bridge.py"
TOKEN = "b" * 64
START = b"\x1b]777;tbx;start\x07"
END = b"\x1b]777;tbx;end\x07"


class Client:
    def __init__(self, port):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=4)
        self.sock.settimeout(None)
        self.buffer = bytearray()
        self.send({"token": TOKEN})
        auth = self.recv()
        assert auth.get("status") == "AUTH_OK", auth

    def send(self, value):
        self.sock.sendall(json.dumps(value, separators=(",", ":")).encode() + b"\n")

    def recv(self, timeout=8):
        deadline = time.time() + timeout
        while time.time() < deadline:
            index = self.buffer.find(b"\n")
            if index >= 0:
                raw = bytes(self.buffer[:index])
                del self.buffer[:index + 1]
                if raw:
                    return json.loads(raw.decode("utf-8"))
                continue
            ready, _, _ = select.select([self.sock], [], [], max(0, deadline - time.time()))
            if not ready:
                break
            chunk = self.sock.recv(16384)
            if not chunk:
                raise RuntimeError("bridge socket closed")
            self.buffer.extend(chunk)
        raise TimeoutError("bridge frame timeout")

    def create(self, cwd, name, restore=False):
        request = {
            "action": "create", "cwd": cwd, "rows": 24, "cols": 80,
            "profile": True, "persistent_name": name, "restore_only": restore
        }
        self.send(request)
        while True:
            frame = self.recv()
            if frame.get("status") == "ERROR":
                raise AssertionError(frame.get("message", frame))
            if frame.get("status") == "CREATED":
                assert frame.get("capture_enabled") is True, frame
                self.sid = frame["session"]
                return

    def capture_command(self, command, expected):
        self.send({
            "action": "input", "session": self.sid,
            "data": base64.b64encode(command.encode("utf-8") + b"\n").decode("ascii")
        })
        captured = bytearray()
        deadline = time.time() + 12
        while time.time() < deadline:
            frame = self.recv(max(0.2, deadline - time.time()))
            if frame.get("event") == "capture":
                captured.extend(base64.b64decode(frame["data"]))
                if END in captured:
                    break
        assert START in captured, "START marker missing from FIFO capture: " + repr(bytes(captured[-1000:]))
        assert END in captured, "END marker missing from FIFO capture: " + repr(bytes(captured[-1000:]))
        assert expected.encode("utf-8") in captured, "expected output missing: " + repr(bytes(captured[-1500:]))
        return bytes(captured)

    def close_session(self):
        self.send({"action": "close", "session": self.sid})
        while True:
            frame = self.recv()
            if frame.get("status") == "CLOSED":
                break
            if frame.get("status") == "ERROR":
                raise AssertionError(frame)
        self.sid = None
        self.sock.close()

    def close(self):
        try:
            self.sock.close()
        except OSError:
            pass


tmux = shutil.which("tmux")
if not tmux:
    raise SystemExit("TMUX_NOT_INSTALLED")
probe = socket.socket()
probe.bind(("127.0.0.1", 0))
port = probe.getsockname()[1]
probe.close()
process = subprocess.Popen(
    [sys.executable, SERVER, "--host", "127.0.0.1", "--port", str(port), "--token", TOKEN],
    stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
    text=True, bufsize=1
)
name = "tbx_capture_test_" + uuid.uuid4().hex[:10]
clients = []
try:
    first = None
    for _ in range(60):
        try:
            first = Client(port)
            break
        except OSError:
            if process.poll() is not None:
                raise RuntimeError("bridge exited: " + (process.stdout.read() or ""))
            time.sleep(0.1)
    if first is None:
        raise RuntimeError("bridge startup timeout")
    clients.append(first)
    first.create(os.path.expanduser("~"), name)
    payload = "printf 'CAPTURE-FIRST-111\\n'; printf 'مرحبا\\n'; printf 'CAPTURE-LAST-333\\n'"
    captured = first.capture_command(payload, "CAPTURE-LAST-333")
    assert "CAPTURE-FIRST-111".encode() in captured
    assert "مرحبا".encode("utf-8") in captured
    print("TMUX_FIFO_CAPTURE_MULTILINE_UTF8_OK")
    large = first.capture_command("seq 1 200", "200")
    for sample in (b"1", b"50", b"100", b"200"):
        assert sample in large, "large output sample missing: " + repr(sample)
    print("TMUX_FIFO_CAPTURE_LARGE_OUTPUT_OK")

    first.close_session()
    restored = Client(port)
    clients.append(restored)
    restored.create(os.path.expanduser("~"), name, restore=True)
    restored.capture_command("printf 'CAPTURE-RESTORE-OK\\n'", "CAPTURE-RESTORE-OK")
    print("TMUX_FIFO_CAPTURE_RESTORE_OK")

    restored.close_session()
    destroy = Client(port)
    clients.append(destroy)
    destroy.send({"action": "destroy", "persistent_name": name})
    result = destroy.recv()
    assert result.get("status") == "DESTROYED", result
    print("TMUX_FIFO_CAPTURE_CLEANUP_OK")
finally:
    for client in clients:
        client.close()
    try:
        subprocess.run(
            [tmux, "kill-session", "-t", "=" + name],
            stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL, timeout=5
        )
    except Exception:
        pass
    try:
        process.wait(timeout=3)
    except subprocess.TimeoutExpired:
        process.terminate()
        try:
            process.wait(timeout=3)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait(timeout=3)
