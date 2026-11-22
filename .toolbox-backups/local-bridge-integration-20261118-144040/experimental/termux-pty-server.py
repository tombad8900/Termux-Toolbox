#!/usr/bin/env python3
"""Authenticated loopback PTY broker for Termux Toolbox.

Protocol:
  Client handshake: one JSON line {"token":"<64 hex>","cols":80,"rows":24}
  Server handshake: OK\n
  Frames: 1-byte type + 4-byte unsigned big-endian payload length + payload.
  Client types: I=input bytes, R=JSON resize, X=close.
  Server types: O=terminal output bytes, E=JSON process exit status.
"""
import argparse
import hmac
import json
import os
import pty
import re
import select
import signal
import socket
import struct
import sys
import termios
import threading
import time
import fcntl

PROTOCOL_MAX = 65536
MAX_SESSIONS = 4
active_sessions = 0
active_lock = threading.Lock()
stop_event = threading.Event()


def send_frame(sock, kind, payload=b""):
    sock.sendall(kind.encode("ascii") + struct.pack("!I", len(payload)) + payload)


def read_handshake(conn):
    data = bytearray()
    while b"\n" not in data and len(data) <= 8192:
        chunk = conn.recv(1024)
        if not chunk:
            raise ConnectionError("handshake closed")
        data.extend(chunk)
    if len(data) > 8192 or b"\n" not in data:
        raise ValueError("invalid handshake length")
    line, _ = bytes(data).split(b"\n", 1)
    return json.loads(line.decode("utf-8"))


def set_winsize(fd, cols, rows):
    cols = max(20, min(int(cols), 300))
    rows = max(5, min(int(rows), 120))
    fcntl.ioctl(fd, termios.TIOCSWINSZ, struct.pack("HHHH", rows, cols, 0, 0))


def stop_child(pid):
    try:
        os.killpg(pid, signal.SIGHUP)
    except ProcessLookupError:
        return
    except OSError:
        try:
            os.kill(pid, signal.SIGHUP)
        except OSError:
            return
    deadline = time.monotonic() + 0.8
    while time.monotonic() < deadline:
        try:
            ended, _ = os.waitpid(pid, os.WNOHANG)
            if ended == pid:
                return
        except ChildProcessError:
            return
        time.sleep(0.05)
    try:
        os.killpg(pid, signal.SIGKILL)
    except OSError:
        try:
            os.kill(pid, signal.SIGKILL)
        except OSError:
            pass
    try:
        os.waitpid(pid, 0)
    except ChildProcessError:
        pass


def session_worker(conn, expected_token):
    global active_sessions
    pid = None
    master = None
    child_reaped = False
    try:
        conn.settimeout(8.0)
        hello = read_handshake(conn)
        supplied = hello.get("token", "")
        if not isinstance(supplied, str) or not hmac.compare_digest(supplied, expected_token):
            conn.sendall(b"DENIED\n")
            return
        with active_lock:
            if active_sessions >= MAX_SESSIONS:
                conn.sendall(b"BUSY\n")
                return
            active_sessions += 1
            counted = True
        conn.settimeout(None)

        cols = int(hello.get("cols", 80))
        rows = int(hello.get("rows", 24))
        pid, master = pty.fork()
        if pid == 0:
            try:
                env = os.environ.copy()
                env["TERM"] = "xterm-256color"
                env["COLORTERM"] = "truecolor"
                env["PYTHONUNBUFFERED"] = "1"
                home = env.get("HOME", "/data/data/com.termux/files/home")
                os.chdir(home)
                shell = env.get("SHELL") or (env.get("PREFIX", "/data/data/com.termux/files/usr") + "/bin/bash")
                os.execve(shell, [shell, "--login", "-i"], env)
            except BaseException as exc:
                try:
                    os.write(2, ("Termux Toolbox PTY startup failed: " + str(exc) + "\r\n").encode())
                except OSError:
                    pass
                os._exit(127)

        set_winsize(master, cols, rows)
        os.set_blocking(master, False)
        conn.setblocking(False)
        conn.sendall(b"OK\n")
        incoming = bytearray()
        client_open = True
        exit_code = None

        while client_open and exit_code is None:
            try:
                readable, _, exceptional = select.select([conn, master], [], [conn, master], 0.5)
            except (OSError, ValueError):
                break
            if exceptional:
                break

            if conn in readable:
                try:
                    chunk = conn.recv(65536)
                except BlockingIOError:
                    chunk = None
                except OSError:
                    chunk = b""
                if chunk == b"":
                    client_open = False
                elif chunk:
                    incoming.extend(chunk)
                    while len(incoming) >= 5:
                        kind = chr(incoming[0])
                        length = struct.unpack("!I", incoming[1:5])[0]
                        if length > PROTOCOL_MAX:
                            client_open = False
                            break
                        if len(incoming) < 5 + length:
                            break
                        payload = bytes(incoming[5:5 + length])
                        del incoming[:5 + length]
                        if kind == "I":
                            offset = 0
                            while offset < len(payload):
                                try:
                                    _, writable, _ = select.select([], [master], [], 1.0)
                                    if not writable:
                                        break
                                    offset += os.write(master, payload[offset:])
                                except (BlockingIOError, InterruptedError):
                                    continue
                                except OSError:
                                    client_open = False
                                    break
                        elif kind == "R":
                            try:
                                size = json.loads(payload.decode("utf-8"))
                                set_winsize(master, size["cols"], size["rows"])
                            except (ValueError, KeyError, TypeError, OSError):
                                pass
                        elif kind == "X":
                            client_open = False
                            break
                        else:
                            client_open = False
                            break

            if master in readable:
                try:
                    output = os.read(master, 65536)
                    if output:
                        send_frame(conn, "O", output)
                except BlockingIOError:
                    pass
                except OSError:
                    # Linux PTY masters commonly report EIO after the child exits.
                    pass

            if pid is not None and not child_reaped:
                try:
                    ended, status = os.waitpid(pid, os.WNOHANG)
                    if ended == pid:
                        child_reaped = True
                        if os.WIFEXITED(status):
                            exit_code = os.WEXITSTATUS(status)
                        elif os.WIFSIGNALED(status):
                            exit_code = 128 + os.WTERMSIG(status)
                        else:
                            exit_code = 1
                except ChildProcessError:
                    child_reaped = True
                    exit_code = 1

        if pid is not None and not child_reaped:
            stop_child(pid)
            child_reaped = True
        if exit_code is not None:
            try:
                send_frame(conn, "E", json.dumps({"exitCode": exit_code}).encode("utf-8"))
            except OSError:
                pass
    except (ConnectionError, OSError, ValueError, json.JSONDecodeError):
        pass
    finally:
        if master is not None:
            try:
                os.close(master)
            except OSError:
                pass
        try:
            conn.close()
        except OSError:
            pass
        if "counted" in locals() and counted:
            with active_lock:
                active_sessions = max(0, active_sessions - 1)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, required=True)
    parser.add_argument("--token", required=True)
    args = parser.parse_args()
    if args.host != "127.0.0.1":
        parser.error("only 127.0.0.1 is permitted")
    if not 1024 <= args.port <= 65535:
        parser.error("port must be 1024..65535")
    if not re.fullmatch(r"[0-9a-fA-F]{64}", args.token):
        parser.error("token must be 64 hexadecimal characters")

    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind(("127.0.0.1", args.port))
    server.listen(8)
    server.settimeout(0.5)
    print("PTY_BROKER_READY", flush=True)
    try:
        while not stop_event.is_set():
            try:
                conn, address = server.accept()
            except socket.timeout:
                continue
            except OSError:
                break
            if address[0] != "127.0.0.1":
                conn.close()
                continue
            worker = threading.Thread(target=session_worker, args=(conn, args.token), daemon=True)
            worker.start()
    finally:
        server.close()


if __name__ == "__main__":
    main()

