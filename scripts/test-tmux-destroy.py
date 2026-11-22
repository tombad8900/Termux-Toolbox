import base64, json, os, select, shutil, socket, subprocess, sys, time, uuid

SERVER = "app/src/main/assets/termux-local-bridge.py"
TOKEN = "b" * 64
TMUX = shutil.which("tmux") or os.path.join(os.environ.get("PREFIX", ""), "bin", "tmux")
NAME = "tbx_test_" + uuid.uuid4().hex[:12]
EXTERNAL = "tbx_test_external_" + uuid.uuid4().hex[:8]

class Client:
    def __init__(self, port):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=3)
        self.file = self.sock.makefile("rwb")
        self.sock.settimeout(8)
        self.send({"token": TOKEN})
        assert self.recv().get("status") == "AUTH_OK"

    def send(self, obj):
        self.file.write(json.dumps(obj).encode() + b"\n")
        self.file.flush()

    def recv(self):
        line = self.file.readline()
        if not line:
            raise RuntimeError("bridge disconnected")
        return json.loads(line)

    def wait(self, status):
        end = time.time() + 10
        while time.time() < end:
            item = self.recv()
            if item.get("status") == "ERROR":
                if status == "ERROR":
                    return item
                raise RuntimeError(item)
            if item.get("status") == status:
                return item
        raise TimeoutError(status)

    def create(self, name):
        self.send({
            "action": "create", "cwd": os.path.expanduser("~"),
            "rows": 24, "cols": 80, "profile": False,
            "persistent_name": name
        })
        return self.wait("CREATED")

    def command(self, sid, command, marker):
        payload = (command + "; printf '%s\\n' '" + marker + "'\n").encode()
        self.send({
            "action": "input", "session": sid,
            "data": base64.b64encode(payload).decode()
        })
        end = time.time() + 10
        output = bytearray()
        while time.time() < end:
            item = self.recv()
            if item.get("event") == "output":
                output.extend(base64.b64decode(item["data"]))
                if marker.encode() in output:
                    return bytes(output)
        raise TimeoutError("output marker missing: " + marker)

    def destroy(self, name):
        self.send({"action": "destroy", "persistent_name": name})
        return self.wait("DESTROYED")

    def close(self):
        try:
            self.file.close()
        except Exception:
            pass
        try:
            self.sock.close()
        except Exception:
            pass

assert os.path.isfile(TMUX), "tmux missing"
probe = socket.socket()
probe.bind(("127.0.0.1", 0))
port = probe.getsockname()[1]
probe.close()

proc = subprocess.Popen(
    [sys.executable, SERVER, "--host", "127.0.0.1",
     "--port", str(port), "--token", TOKEN],
    stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
    stderr=subprocess.DEVNULL
)
clients = []
external_created = False

def connect():
    for _ in range(60):
        try:
            c = Client(port)
            clients.append(c)
            return c
        except OSError:
            if proc.poll() is not None:
                raise RuntimeError("bridge exited during startup")
            time.sleep(0.1)
    raise TimeoutError("bridge startup")

try:
    first = connect()
    created = first.create(NAME)
    sid = created["session"]
    first.command(sid, "export TBX_DESTROY_TEST=restored", "SET_DONE")
    first.close()

    second = connect()
    restored = second.create(NAME)
    sid2 = restored["session"]
    second.command(sid2, 'printf "%s" "$TBX_DESTROY_TEST"', "RESTORE_DONE")
    print("TMUX_RECONNECT_OK")
    second.close()

    destroyer = connect()
    destroyer.destroy(NAME)
    print("OWNED_SESSION_DESTROYED_OK")

    check = subprocess.run(
        [TMUX, "has-session", "-t", "=" + NAME],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL
    )
    assert check.returncode != 0, "owned session still exists"

    ext = subprocess.run(
        [TMUX, "new-session", "-d", "-s", EXTERNAL],
        stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True
    )
    assert ext.returncode == 0, ext.stdout
    external_created = True

    rejector = connect()
    rejector.send({"action": "destroy", "persistent_name": EXTERNAL})
    result = rejector.wait("ERROR")
    assert "not owned" in result.get("message", ""), result

    remains = subprocess.run(
        [TMUX, "has-session", "-t", "=" + EXTERNAL],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL
    )
    assert remains.returncode == 0, "external session was removed"
    print("EXTERNAL_SESSION_PROTECTED_OK")
    print("TMUX_DESTROY_TEST_OK")

finally:
    for c in clients:
        c.close()
    if external_created:
        subprocess.run(
            [TMUX, "kill-session", "-t", "=" + EXTERNAL],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL
        )
    if proc.poll() is None:
        proc.terminate()
        try:
            proc.wait(timeout=4)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait()
