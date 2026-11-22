#!/usr/bin/env python3
"""Authenticated Termux loopback bridge with isolated Popen-backed PTY sessions."""
import argparse
import base64
import binascii
import errno
import fcntl
import hmac
import json
import os
import pty
import re
import select
import shutil
import signal
import socket
import struct
import subprocess
import threading
import uuid

PREFIX = "/data/data/com.termux/files/usr"
BASH = PREFIX + "/bin/bash"
SETSID = PREFIX + "/bin/setsid"
if not os.path.isfile(SETSID):
    SETSID = shutil.which("setsid") or SETSID

MAX_LINE = 1024 * 1024
MAX_INPUT = 65536
MAX_SESSIONS = 8
STOP = threading.Event()
SESSIONS = {}
SESSIONS_LOCK = threading.Lock()

PROMPT_CAPTURE_HOOK = (
    "__tbx_status=$?; "
    "__tbx_prompt_hook(){ local __tbx_rc=$__tbx_status; "
    "if [[ ${__tbx_capture_active:-0} == 1 ]]; then printf '\\033]777;tbx;end\\007'; fi; "
    "__tbx_capture_active=1; "
    "if [[ ${__tbx_ps0_saved+x} != x ]]; then __tbx_ps0_saved=${PS0-}; fi; "
    "PS0=\"${__tbx_ps0_saved}\"$'\\033]777;tbx;start\\007'; "
    "return \"$__tbx_rc\"; }; __tbx_prompt_hook"
)

class JsonLineReader:
    def __init__(self, conn):
        self.conn = conn
        self.buffer = bytearray()

    def read(self):
        while True:
            index = self.buffer.find(b"\n")
            if index >= 0:
                raw = bytes(self.buffer[:index])
                del self.buffer[:index + 1]
                if not raw:
                    continue
                return json.loads(raw.decode("utf-8"))
            if len(self.buffer) > MAX_LINE:
                raise ValueError("request line too large")
            chunk = self.conn.recv(16384)
            if not chunk:
                raise ConnectionError("peer closed")
            self.buffer.extend(chunk)


def send_frame(conn, lock, value):
    raw = json.dumps(value, separators=(",", ":"), ensure_ascii=False).encode("utf-8") + b"\n"
    with lock:
        conn.sendall(raw)


def valid_cwd(value):
    if not isinstance(value, str) or not value or "\x00" in value:
        raise ValueError("invalid working directory")
    if not os.path.isabs(value):
        raise ValueError("working directory must be absolute")
    path = os.path.realpath(value)
    if not os.path.isdir(path):
        raise ValueError("working directory does not exist or is not a directory")
    return path


def bounded_size(rows, cols):
    rows, cols = int(rows), int(cols)
    if not (2 <= rows <= 300 and 10 <= cols <= 500):
        raise ValueError("terminal size outside allowed range")
    return rows, cols


class PtySession:
    def __init__(self, sid, cwd, rows, cols, profile, persistent_name=None, restore_only=False):
        self.sid = sid
        self.master = None
        self.slave = None
        self.process = None
        self.closed = threading.Event()
        self.finished = threading.Event()
        self.read_thread = None
        self.write_lock = threading.Lock()
        self.close_lock = threading.Lock()
        self.exit_code = None
        self.capture_enabled = False

        self.master, self.slave = pty.openpty()
        try:
            fcntl.ioctl(
                self.slave, termios_TIOCSWINSZ(),
                struct.pack("HHHH", rows, cols, 0, 0)
            )
            env = os.environ.copy()
            env["TERM"] = "xterm-256color"
            env["COLORTERM"] = "truecolor"
            env["COLUMNS"] = str(cols)
            env["LINES"] = str(rows)
            if profile:
                shell_args = ["-l", "-i"]
            else:
                env["PS1"] = "__TBX_" + sid + "__"
                env["PROMPT_COMMAND"] = ""
                shell_args = ["--noprofile", "--norc", "-i"]

            if not os.path.isfile(SETSID) or not os.access(SETSID, os.X_OK):
                raise RuntimeError("setsid executable is unavailable")
            command = [SETSID, "-c", BASH] + shell_args
            if persistent_name is not None:
                tmux = shutil.which("tmux") or os.path.join(PREFIX, "bin", "tmux")
                if not os.path.isfile(tmux) or not os.access(tmux, os.X_OK):
                    raise RuntimeError("tmux is not installed or executable")

                existing = subprocess.run(
                    [tmux, "has-session", "-t", "=" + persistent_name],
                    stdin=subprocess.DEVNULL,
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                    timeout=5
                )

                if existing.returncode == 0:
                    capture_marker = subprocess.run(
                        [tmux, "show-options", "-qv", "-t", persistent_name,
                         "@termux_toolbox_capture"],
                        stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                        stderr=subprocess.DEVNULL, text=True, timeout=5
                    )
                    self.capture_enabled = (
                        capture_marker.returncode == 0 and
                        capture_marker.stdout.strip() == "1"
                    )
                    marker = subprocess.run(
                        [tmux, "show-options", "-qv", "-t", persistent_name,
                         "@termux_toolbox"],
                        stdin=subprocess.DEVNULL,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.DEVNULL,
                        text=True,
                        timeout=5
                    )
                    if marker.returncode != 0 or marker.stdout.strip() != "1":
                        raise RuntimeError("session exists but is not owned by Termux Toolbox")
                else:
                    if restore_only:
                        raise RuntimeError("persistent session not found; restore refused")
                    created = subprocess.run(
                        [tmux, "new-session", "-d", "-e",
                         "PROMPT_COMMAND=" + PROMPT_CAPTURE_HOOK,
                         "-s", persistent_name, "-c", cwd],
                        stdin=subprocess.DEVNULL,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.STDOUT,
                        text=True,
                        timeout=10
                    )
                    if created.returncode != 0:
                        detail = (created.stdout or "").strip()
                        raise RuntimeError(
                            "could not create persistent tmux session" +
                            (": " + detail[:240] if detail else
                             " (tmux exit " + str(created.returncode) + ")")
                        )

                    marked = subprocess.run(
                        [tmux, "set-option", "-t", persistent_name,
                         "@termux_toolbox", "1"],
                        stdin=subprocess.DEVNULL,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.STDOUT,
                        text=True,
                        timeout=5
                    )
                    if marked.returncode != 0:
                        subprocess.run(
                            [tmux, "kill-session", "-t", persistent_name],
                            stdin=subprocess.DEVNULL,
                            stdout=subprocess.DEVNULL,
                            stderr=subprocess.DEVNULL,
                            timeout=5
                        )
                        raise RuntimeError("could not mark session ownership")

                    capture_marked = subprocess.run(
                        [tmux, "set-option", "-t", persistent_name,
                         "@termux_toolbox_capture", "1"],
                        stdin=subprocess.DEVNULL, stdout=subprocess.PIPE,
                        stderr=subprocess.STDOUT, text=True, timeout=5
                    )
                    if capture_marked.returncode != 0:
                        subprocess.run(
                            [tmux, "kill-session", "-t", persistent_name],
                            stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                            stderr=subprocess.DEVNULL, timeout=5
                        )
                        raise RuntimeError("could not enable terminal output capture")
                    self.capture_enabled = True

                command = [
                    SETSID, "-c", tmux, "attach-session",
                    "-t", "=" + persistent_name
                ]

            self.process = subprocess.Popen(
                command,
                stdin=self.slave,
                stdout=self.slave,
                stderr=self.slave,
                close_fds=True,
                cwd=cwd,
                env=env
            )
        except BaseException:
            self._close_fds()
            raise
        finally:
            if self.slave is not None:
                try:
                    os.close(self.slave)
                except OSError:
                    pass
                self.slave = None

    def start_reader(self, conn, send_lock):
        self.read_thread = threading.Thread(
            target=self._read_loop, args=(conn, send_lock),
            name="TermuxPTY-" + self.sid, daemon=True
        )
        self.read_thread.start()

    def _read_loop(self, conn, send_lock):
        try:
            while not self.closed.is_set():
                ready, _, _ = select.select([self.master], [], [], 0.2)
                if ready:
                    try:
                        chunk = os.read(self.master, 16384)
                    except OSError as exc:
                        if exc.errno in (errno.EIO, errno.EBADF):
                            break
                        raise
                    if not chunk:
                        break
                    send_frame(conn, send_lock, {
                        "event": "output",
                        "session": self.sid,
                        "data": base64.b64encode(chunk).decode("ascii")
                    })
                elif self.process.poll() is not None:
                    break
        except (OSError, ConnectionError):
            pass
        finally:
            if self.process is not None:
                self.exit_code = self.process.poll()
            self.finished.set()
            # A completed PTY must stop consuming capacity even if its
            # socket handler is still waiting for the client to close.
            with SESSIONS_LOCK:
                if SESSIONS.get(self.sid) is self:
                    SESSIONS.pop(self.sid, None)
            if not self.closed.is_set():
                try:
                    send_frame(conn, send_lock, {
                        "event": "exit", "session": self.sid,
                        "exit_code": self.exit_code if self.exit_code is not None else -1
                    })
                except OSError:
                    pass

    def write(self, data):
        if self.closed.is_set() or self.finished.is_set() or self.process.poll() is not None:
            raise RuntimeError("terminal session is not running")
        with self.write_lock:
            view = memoryview(data)
            while view:
                written = os.write(self.master, view)
                if written <= 0:
                    raise OSError("PTY write returned no progress")
                view = view[written:]

    def resize(self, rows, cols):
        rows, cols = bounded_size(rows, cols)
        if self.closed.is_set() or self.finished.is_set():
            raise RuntimeError("terminal session is not running")
        fcntl.ioctl(
            self.master, termios_TIOCSWINSZ(),
            struct.pack("HHHH", rows, cols, 0, 0)
        )
        return rows, cols

    def _close_fds(self):
        for fd_name in ("master", "slave"):
            fd = getattr(self, fd_name, None)
            if fd is not None:
                try:
                    os.close(fd)
                except OSError:
                    pass
                setattr(self, fd_name, None)

    def close(self):
        with self.close_lock:
            if self.closed.is_set():
                return
            self.closed.set()
            process = self.process
            if process is not None and process.poll() is None:
                for sig, timeout in ((signal.SIGHUP, 1.0), (signal.SIGTERM, 1.0), (signal.SIGKILL, 1.0)):
                    try:
                        os.killpg(process.pid, sig)
                    except ProcessLookupError:
                        pass
                    except OSError:
                        try:
                            process.send_signal(sig)
                        except OSError:
                            pass
                    try:
                        process.wait(timeout=timeout)
                        break
                    except subprocess.TimeoutExpired:
                        continue
            self._close_fds()
        if self.read_thread is not None and self.read_thread is not threading.current_thread():
            self.read_thread.join(timeout=0.5)


def prune_finished_sessions():
    stale = []
    with SESSIONS_LOCK:
        for sid, item in list(SESSIONS.items()):
            process = item.process
            if item.finished.is_set() or (process is not None and process.poll() is not None):
                SESSIONS.pop(sid, None)
                stale.append(item)
    for item in stale:
        item.close()


def termios_TIOCSWINSZ():
    import termios
    return termios.TIOCSWINSZ


def handle_client(conn, token):
    reader = JsonLineReader(conn)
    send_lock = threading.Lock()
    session = None
    try:
        conn.settimeout(5.0)
        hello = reader.read()
        supplied = hello.get("token", "") if isinstance(hello, dict) else ""
        if not isinstance(supplied, str) or not hmac.compare_digest(supplied, token):
            send_frame(conn, send_lock, {"status": "DENIED"})
            return
        send_frame(conn, send_lock, {"status": "AUTH_OK"})
        conn.settimeout(None)

        while not STOP.is_set():
            request = reader.read()
            if not isinstance(request, dict):
                send_frame(conn, send_lock, {"status": "ERROR", "message": "request must be an object"})
                continue
            action = request.get("action")

            if action == "ping":
                send_frame(conn, send_lock, {"status": "PONG", "protocol": 2})
            elif action == "status":
                with SESSIONS_LOCK:
                    count = len(SESSIONS)
                send_frame(conn, send_lock, {"status": "RUNNING", "sessions": count})
            elif action == "stop":
                send_frame(conn, send_lock, {"status": "STOPPED"})
                STOP.set()
                return
            elif action == "destroy":
                try:
                    if session is not None:
                        raise ValueError("destroy requires a separate connection")
                    name = request.get("persistent_name")
                    if not isinstance(name, str) or not re.fullmatch(
                        r"tbx_[A-Za-z0-9_-]{1,44}", name
                    ):
                        raise ValueError("invalid persistent session name")

                    tmux = shutil.which("tmux") or os.path.join(PREFIX, "bin", "tmux")
                    if not os.path.isfile(tmux) or not os.access(tmux, os.X_OK):
                        raise RuntimeError("tmux is not installed or executable")

                    marker = subprocess.run(
                        [tmux, "show-options", "-qv", "-t", name,
                         "@termux_toolbox"],
                        stdin=subprocess.DEVNULL,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.DEVNULL,
                        text=True,
                        timeout=5
                    )
                    if marker.returncode != 0 or marker.stdout.strip() != "1":
                        raise ValueError("session is not owned by Termux Toolbox")

                    killed = subprocess.run(
                        [tmux, "kill-session", "-t", "=" + name],
                        stdin=subprocess.DEVNULL,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.STDOUT,
                        text=True,
                        timeout=5
                    )
                    if killed.returncode != 0:
                        raise RuntimeError("could not destroy persistent session")

                    send_frame(conn, send_lock, {
                        "status": "DESTROYED", "persistent_name": name
                    })
                except Exception as exc:
                    send_frame(conn, send_lock, {
                        "status": "ERROR", "message": str(exc)[:300]
                    })
            elif action == "create":
                if session is not None:
                    send_frame(conn, send_lock, {"status": "ERROR", "message": "one PTY session is allowed per connection"})
                    continue
                try:
                    cwd = valid_cwd(request.get("cwd", os.path.expanduser("~")))
                    rows, cols = bounded_size(request.get("rows", 24), request.get("cols", 80))
                    persistent_name = request.get("persistent_name")
                    if persistent_name is not None:
                        if not isinstance(persistent_name, str) or not re.fullmatch(r"tbx_[A-Za-z0-9_-]{1,44}", persistent_name):
                            raise ValueError("invalid persistent session name")
                    restore_only = request.get("restore_only", False)
                    if not isinstance(restore_only, bool):
                        raise ValueError("restore_only must be boolean")
                    if restore_only and persistent_name is None:
                        raise ValueError("restore requires persistent session name")
                    profile = request.get("profile", True)
                    if not isinstance(profile, bool):
                        raise ValueError("profile must be boolean")
                    prune_finished_sessions()
                    with SESSIONS_LOCK:
                        if len(SESSIONS) >= MAX_SESSIONS:
                            raise RuntimeError("maximum PTY sessions reached")
                        sid = uuid.uuid4().hex[:16]
                        session = PtySession(sid, cwd, rows, cols, profile, persistent_name, restore_only)
                        SESSIONS[sid] = session
                    send_frame(conn, send_lock, {
                        "status": "CREATED", "session": sid,
                        "pid": session.process.pid, "rows": rows, "cols": cols,
                        "persistent": persistent_name is not None,
                        "capture_enabled": session.capture_enabled
                    })
                    session.start_reader(conn, send_lock)
                except Exception as exc:
                    if session is not None and session.sid not in SESSIONS:
                        session.close()
                        session = None
                    send_frame(conn, send_lock, {"status": "ERROR", "message": str(exc)[:300]})
            elif action == "input":
                try:
                    if session is None or request.get("session") != session.sid:
                        raise ValueError("unknown PTY session")
                    encoded = request.get("data", "")
                    if not isinstance(encoded, str):
                        raise ValueError("input data must be base64 text")
                    data = base64.b64decode(encoded, validate=True)
                    if len(data) > MAX_INPUT:
                        raise ValueError("PTY input too large")
                    session.write(data)
                    send_frame(conn, send_lock, {"status": "INPUT_OK", "session": session.sid})
                except (ValueError, binascii.Error, OSError, RuntimeError) as exc:
                    send_frame(conn, send_lock, {"status": "ERROR", "message": str(exc)[:300]})
            elif action == "resize":
                try:
                    if session is None or request.get("session") != session.sid:
                        raise ValueError("unknown PTY session")
                    rows, cols = session.resize(request.get("rows", 24), request.get("cols", 80))
                    send_frame(conn, send_lock, {"status": "RESIZED", "rows": rows, "cols": cols})
                except (ValueError, OSError, RuntimeError) as exc:
                    send_frame(conn, send_lock, {"status": "ERROR", "message": str(exc)[:300]})
            elif action == "close":
                if session is None or request.get("session") != session.sid:
                    send_frame(conn, send_lock, {"status": "ERROR", "message": "unknown PTY session"})
                    continue
                sid = session.sid
                session.close()
                with SESSIONS_LOCK:
                    SESSIONS.pop(sid, None)
                session = None
                send_frame(conn, send_lock, {"status": "CLOSED", "session": sid})
                return
            else:
                send_frame(conn, send_lock, {"status": "ERROR", "message": "unsupported action"})
    except (ConnectionError, OSError, ValueError, json.JSONDecodeError):
        pass
    finally:
        if session is not None:
            session.close()
            with SESSIONS_LOCK:
                SESSIONS.pop(session.sid, None)
        try:
            conn.close()
        except OSError:
            pass


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, required=True)
    parser.add_argument("--token", required=True)
    args = parser.parse_args()
    if args.host != "127.0.0.1":
        parser.error("only loopback is allowed")
    if not 1024 <= args.port <= 65535:
        parser.error("invalid port")
    if not isinstance(args.token, str) or len(args.token) != 64 or any(c not in "0123456789abcdef" for c in args.token):
        parser.error("invalid token")
    if not os.path.isfile(BASH):
        parser.error("Termux bash executable not found")

    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind(("127.0.0.1", args.port))
    server.listen(16)
    server.settimeout(0.25)
    print("LOCAL_BRIDGE_READY_PTY_POPEN", flush=True)
    try:
        while not STOP.is_set():
            try:
                conn, address = server.accept()
            except socket.timeout:
                continue
            except OSError:
                break
            if address[0] != "127.0.0.1":
                conn.close()
                continue
            threading.Thread(
                target=handle_client, args=(conn, args.token),
                name="TermuxBridgeClient", daemon=True
            ).start()
    finally:
        server.close()
        with SESSIONS_LOCK:
            active = list(SESSIONS.values())
            SESSIONS.clear()
        for item in active:
            item.close()


if __name__ == "__main__":
    main()
\\033]777;tbx;start\\007'; "
    "return \"$__tbx_rc\"; }; __tbx_prompt_hook"
)


class JsonLineReader:
    def __init__(self, conn):
        self.conn = conn
        self.buffer = bytearray()

    def read(self):
        while True:
            index = self.buffer.find(b"\n")
            if index >= 0:
                raw = bytes(self.buffer[:index])
                del self.buffer[:index + 1]
                if not raw:
                    continue
                return json.loads(raw.decode("utf-8"))
            if len(self.buffer) > MAX_LINE:
                raise ValueError("request line too large")
            chunk = self.conn.recv(16384)
            if not chunk:
                raise ConnectionError("peer closed")
            self.buffer.extend(chunk)


def send_frame(conn, lock, value):
    raw = json.dumps(value, separators=(",", ":"), ensure_ascii=False).encode("utf-8") + b"\n"
    with lock:
        conn.sendall(raw)


def valid_cwd(value):
    if not isinstance(value, str) or not value or "\x00" in value:
        raise ValueError("invalid working directory")
    if not os.path.isabs(value):
        raise ValueError("working directory must be absolute")
    path = os.path.realpath(value)
    if not os.path.isdir(path):
        raise ValueError("working directory does not exist or is not a directory")
    return path


def bounded_size(rows, cols):
    rows, cols = int(rows), int(cols)
    if not (2 <= rows <= 300 and 10 <= cols <= 500):
        raise ValueError("terminal size outside allowed range")
    return rows, cols


class PtySession:
    def __init__(self, sid, cwd, rows, cols, profile, persistent_name=None, restore_only=False):
        self.sid = sid
        self.master = None
        self.slave = None
        self.process = None
        self.closed = threading.Event()
        self.finished = threading.Event()
        self.read_thread = None
        self.write_lock = threading.Lock()
        self.close_lock = threading.Lock()
        self.exit_code = None

        self.master, self.slave = pty.openpty()
        try:
            fcntl.ioctl(
                self.slave, termios_TIOCSWINSZ(),
                struct.pack("HHHH", rows, cols, 0, 0)
            )
            env = os.environ.copy()
            env["TERM"] = "xterm-256color"
            env["COLORTERM"] = "truecolor"
            env["COLUMNS"] = str(cols)
            env["LINES"] = str(rows)
            if profile:
                shell_args = ["-l", "-i"]
            else:
                env["PS1"] = "__TBX_" + sid + "__"
                env["PROMPT_COMMAND"] = ""
                shell_args = ["--noprofile", "--norc", "-i"]

            if not os.path.isfile(SETSID) or not os.access(SETSID, os.X_OK):
                raise RuntimeError("setsid executable is unavailable")
            command = [SETSID, "-c", BASH] + shell_args
            if persistent_name is not None:
                tmux = shutil.which("tmux") or os.path.join(PREFIX, "bin", "tmux")
                if not os.path.isfile(tmux) or not os.access(tmux, os.X_OK):
                    raise RuntimeError("tmux is not installed or executable")

                existing = subprocess.run(
                    [tmux, "has-session", "-t", "=" + persistent_name],
                    stdin=subprocess.DEVNULL,
                    stdout=subprocess.DEVNULL,
                    stderr=subprocess.DEVNULL,
                    timeout=5
                )

                if existing.returncode == 0:
                    marker = subprocess.run(
                        [tmux, "show-options", "-qv", "-t", persistent_name,
                         "@termux_toolbox"],
                        stdin=subprocess.DEVNULL,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.DEVNULL,
                        text=True,
                        timeout=5
                    )
                    if marker.returncode != 0 or marker.stdout.strip() != "1":
                        raise RuntimeError("session exists but is not owned by Termux Toolbox")
                else:
                    if restore_only:
                        raise RuntimeError("persistent session not found; restore refused")
                    created = subprocess.run(
                        [tmux, "new-session", "-d", "-s", persistent_name, "-c", cwd],
                        stdin=subprocess.DEVNULL,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.STDOUT,
                        text=True,
                        timeout=10
                    )
                    if created.returncode != 0:
                        detail = (created.stdout or "").strip()
                        raise RuntimeError(
                            "could not create persistent tmux session" +
                            (": " + detail[:240] if detail else
                             " (tmux exit " + str(created.returncode) + ")")
                        )

                    marked = subprocess.run(
                        [tmux, "set-option", "-t", persistent_name,
                         "@termux_toolbox", "1"],
                        stdin=subprocess.DEVNULL,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.STDOUT,
                        text=True,
                        timeout=5
                    )
                    if marked.returncode != 0:
                        subprocess.run(
                            [tmux, "kill-session", "-t", persistent_name],
                            stdin=subprocess.DEVNULL,
                            stdout=subprocess.DEVNULL,
                            stderr=subprocess.DEVNULL,
                            timeout=5
                        )
                        raise RuntimeError("could not mark session ownership")

                command = [
                    SETSID, "-c", tmux, "attach-session",
                    "-t", "=" + persistent_name
                ]

            self.process = subprocess.Popen(
                command,
                stdin=self.slave,
                stdout=self.slave,
                stderr=self.slave,
                close_fds=True,
                cwd=cwd,
                env=env
            )
        except BaseException:
            self._close_fds()
            raise
        finally:
            if self.slave is not None:
                try:
                    os.close(self.slave)
                except OSError:
                    pass
                self.slave = None

    def start_reader(self, conn, send_lock):
        self.read_thread = threading.Thread(
            target=self._read_loop, args=(conn, send_lock),
            name="TermuxPTY-" + self.sid, daemon=True
        )
        self.read_thread.start()

    def _read_loop(self, conn, send_lock):
        try:
            while not self.closed.is_set():
                ready, _, _ = select.select([self.master], [], [], 0.2)
                if ready:
                    try:
                        chunk = os.read(self.master, 16384)
                    except OSError as exc:
                        if exc.errno in (errno.EIO, errno.EBADF):
                            break
                        raise
                    if not chunk:
                        break
                    send_frame(conn, send_lock, {
                        "event": "output",
                        "session": self.sid,
                        "data": base64.b64encode(chunk).decode("ascii")
                    })
                elif self.process.poll() is not None:
                    break
        except (OSError, ConnectionError):
            pass
        finally:
            if self.process is not None:
                self.exit_code = self.process.poll()
            self.finished.set()
            # A completed PTY must stop consuming capacity even if its
            # socket handler is still waiting for the client to close.
            with SESSIONS_LOCK:
                if SESSIONS.get(self.sid) is self:
                    SESSIONS.pop(self.sid, None)
            if not self.closed.is_set():
                try:
                    send_frame(conn, send_lock, {
                        "event": "exit", "session": self.sid,
                        "exit_code": self.exit_code if self.exit_code is not None else -1
                    })
                except OSError:
                    pass

    def write(self, data):
        if self.closed.is_set() or self.finished.is_set() or self.process.poll() is not None:
            raise RuntimeError("terminal session is not running")
        with self.write_lock:
            view = memoryview(data)
            while view:
                written = os.write(self.master, view)
                if written <= 0:
                    raise OSError("PTY write returned no progress")
                view = view[written:]

    def resize(self, rows, cols):
        rows, cols = bounded_size(rows, cols)
        if self.closed.is_set() or self.finished.is_set():
            raise RuntimeError("terminal session is not running")
        fcntl.ioctl(
            self.master, termios_TIOCSWINSZ(),
            struct.pack("HHHH", rows, cols, 0, 0)
        )
        return rows, cols

    def _close_fds(self):
        for fd_name in ("master", "slave"):
            fd = getattr(self, fd_name, None)
            if fd is not None:
                try:
                    os.close(fd)
                except OSError:
                    pass
                setattr(self, fd_name, None)

    def close(self):
        with self.close_lock:
            if self.closed.is_set():
                return
            self.closed.set()
            process = self.process
            if process is not None and process.poll() is None:
                for sig, timeout in ((signal.SIGHUP, 1.0), (signal.SIGTERM, 1.0), (signal.SIGKILL, 1.0)):
                    try:
                        os.killpg(process.pid, sig)
                    except ProcessLookupError:
                        pass
                    except OSError:
                        try:
                            process.send_signal(sig)
                        except OSError:
                            pass
                    try:
                        process.wait(timeout=timeout)
                        break
                    except subprocess.TimeoutExpired:
                        continue
            self._close_fds()
        if self.read_thread is not None and self.read_thread is not threading.current_thread():
            self.read_thread.join(timeout=0.5)


def prune_finished_sessions():
    stale = []
    with SESSIONS_LOCK:
        for sid, item in list(SESSIONS.items()):
            process = item.process
            if item.finished.is_set() or (process is not None and process.poll() is not None):
                SESSIONS.pop(sid, None)
                stale.append(item)
    for item in stale:
        item.close()


def termios_TIOCSWINSZ():
    import termios
    return termios.TIOCSWINSZ


def handle_client(conn, token):
    reader = JsonLineReader(conn)
    send_lock = threading.Lock()
    session = None
    try:
        conn.settimeout(5.0)
        hello = reader.read()
        supplied = hello.get("token", "") if isinstance(hello, dict) else ""
        if not isinstance(supplied, str) or not hmac.compare_digest(supplied, token):
            send_frame(conn, send_lock, {"status": "DENIED"})
            return
        send_frame(conn, send_lock, {"status": "AUTH_OK"})
        conn.settimeout(None)

        while not STOP.is_set():
            request = reader.read()
            if not isinstance(request, dict):
                send_frame(conn, send_lock, {"status": "ERROR", "message": "request must be an object"})
                continue
            action = request.get("action")

            if action == "ping":
                send_frame(conn, send_lock, {"status": "PONG", "protocol": 2})
            elif action == "status":
                with SESSIONS_LOCK:
                    count = len(SESSIONS)
                send_frame(conn, send_lock, {"status": "RUNNING", "sessions": count})
            elif action == "stop":
                send_frame(conn, send_lock, {"status": "STOPPED"})
                STOP.set()
                return
            elif action == "destroy":
                try:
                    if session is not None:
                        raise ValueError("destroy requires a separate connection")
                    name = request.get("persistent_name")
                    if not isinstance(name, str) or not re.fullmatch(
                        r"tbx_[A-Za-z0-9_-]{1,44}", name
                    ):
                        raise ValueError("invalid persistent session name")

                    tmux = shutil.which("tmux") or os.path.join(PREFIX, "bin", "tmux")
                    if not os.path.isfile(tmux) or not os.access(tmux, os.X_OK):
                        raise RuntimeError("tmux is not installed or executable")

                    marker = subprocess.run(
                        [tmux, "show-options", "-qv", "-t", name,
                         "@termux_toolbox"],
                        stdin=subprocess.DEVNULL,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.DEVNULL,
                        text=True,
                        timeout=5
                    )
                    if marker.returncode != 0 or marker.stdout.strip() != "1":
                        raise ValueError("session is not owned by Termux Toolbox")

                    killed = subprocess.run(
                        [tmux, "kill-session", "-t", "=" + name],
                        stdin=subprocess.DEVNULL,
                        stdout=subprocess.PIPE,
                        stderr=subprocess.STDOUT,
                        text=True,
                        timeout=5
                    )
                    if killed.returncode != 0:
                        raise RuntimeError("could not destroy persistent session")

                    send_frame(conn, send_lock, {
                        "status": "DESTROYED", "persistent_name": name
                    })
                except Exception as exc:
                    send_frame(conn, send_lock, {
                        "status": "ERROR", "message": str(exc)[:300]
                    })
            elif action == "create":
                if session is not None:
                    send_frame(conn, send_lock, {"status": "ERROR", "message": "one PTY session is allowed per connection"})
                    continue
                try:
                    cwd = valid_cwd(request.get("cwd", os.path.expanduser("~")))
                    rows, cols = bounded_size(request.get("rows", 24), request.get("cols", 80))
                    persistent_name = request.get("persistent_name")
                    if persistent_name is not None:
                        if not isinstance(persistent_name, str) or not re.fullmatch(r"tbx_[A-Za-z0-9_-]{1,44}", persistent_name):
                            raise ValueError("invalid persistent session name")
                    restore_only = request.get("restore_only", False)
                    if not isinstance(restore_only, bool):
                        raise ValueError("restore_only must be boolean")
                    if restore_only and persistent_name is None:
                        raise ValueError("restore requires persistent session name")
                    profile = request.get("profile", True)
                    if not isinstance(profile, bool):
                        raise ValueError("profile must be boolean")
                    prune_finished_sessions()
                    with SESSIONS_LOCK:
                        if len(SESSIONS) >= MAX_SESSIONS:
                            raise RuntimeError("maximum PTY sessions reached")
                        sid = uuid.uuid4().hex[:16]
                        session = PtySession(sid, cwd, rows, cols, profile, persistent_name, restore_only)
                        SESSIONS[sid] = session
                    send_frame(conn, send_lock, {
                        "status": "CREATED", "session": sid,
                        "pid": session.process.pid, "rows": rows, "cols": cols,
                        "persistent": persistent_name is not None
                    })
                    session.start_reader(conn, send_lock)
                except Exception as exc:
                    if session is not None and session.sid not in SESSIONS:
                        session.close()
                        session = None
                    send_frame(conn, send_lock, {"status": "ERROR", "message": str(exc)[:300]})
            elif action == "input":
                try:
                    if session is None or request.get("session") != session.sid:
                        raise ValueError("unknown PTY session")
                    encoded = request.get("data", "")
                    if not isinstance(encoded, str):
                        raise ValueError("input data must be base64 text")
                    data = base64.b64decode(encoded, validate=True)
                    if len(data) > MAX_INPUT:
                        raise ValueError("PTY input too large")
                    session.write(data)
                    send_frame(conn, send_lock, {"status": "INPUT_OK", "session": session.sid})
                except (ValueError, binascii.Error, OSError, RuntimeError) as exc:
                    send_frame(conn, send_lock, {"status": "ERROR", "message": str(exc)[:300]})
            elif action == "resize":
                try:
                    if session is None or request.get("session") != session.sid:
                        raise ValueError("unknown PTY session")
                    rows, cols = session.resize(request.get("rows", 24), request.get("cols", 80))
                    send_frame(conn, send_lock, {"status": "RESIZED", "rows": rows, "cols": cols})
                except (ValueError, OSError, RuntimeError) as exc:
                    send_frame(conn, send_lock, {"status": "ERROR", "message": str(exc)[:300]})
            elif action == "close":
                if session is None or request.get("session") != session.sid:
                    send_frame(conn, send_lock, {"status": "ERROR", "message": "unknown PTY session"})
                    continue
                sid = session.sid
                session.close()
                with SESSIONS_LOCK:
                    SESSIONS.pop(sid, None)
                session = None
                send_frame(conn, send_lock, {"status": "CLOSED", "session": sid})
                return
            else:
                send_frame(conn, send_lock, {"status": "ERROR", "message": "unsupported action"})
    except (ConnectionError, OSError, ValueError, json.JSONDecodeError):
        pass
    finally:
        if session is not None:
            session.close()
            with SESSIONS_LOCK:
                SESSIONS.pop(session.sid, None)
        try:
            conn.close()
        except OSError:
            pass


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, required=True)
    parser.add_argument("--token", required=True)
    args = parser.parse_args()
    if args.host != "127.0.0.1":
        parser.error("only loopback is allowed")
    if not 1024 <= args.port <= 65535:
        parser.error("invalid port")
    if not isinstance(args.token, str) or len(args.token) != 64 or any(c not in "0123456789abcdef" for c in args.token):
        parser.error("invalid token")
    if not os.path.isfile(BASH):
        parser.error("Termux bash executable not found")

    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind(("127.0.0.1", args.port))
    server.listen(16)
    server.settimeout(0.25)
    print("LOCAL_BRIDGE_READY_PTY_POPEN", flush=True)
    try:
        while not STOP.is_set():
            try:
                conn, address = server.accept()
            except socket.timeout:
                continue
            except OSError:
                break
            if address[0] != "127.0.0.1":
                conn.close()
                continue
            threading.Thread(
                target=handle_client, args=(conn, args.token),
                name="TermuxBridgeClient", daemon=True
            ).start()
    finally:
        server.close()
        with SESSIONS_LOCK:
            active = list(SESSIONS.values())
            SESSIONS.clear()
        for item in active:
            item.close()


if __name__ == "__main__":
    main()
