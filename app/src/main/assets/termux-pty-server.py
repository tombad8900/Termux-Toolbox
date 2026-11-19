#!/usr/bin/env python3
"""Authenticated loopback PTY server for Termux Toolbox. Protocol: newline JSON; byte payloads are base64."""
import argparse, base64, errno, fcntl, hmac, json, os, pty, select, signal, socket, struct, termios, threading, time

MAX_LINE = 1024 * 1024
MAX_SESSIONS = 4
sessions = {}
sessions_lock = threading.Lock()
stop_event = threading.Event()

def recv_line(sock):
    data = bytearray()
    while len(data) <= MAX_LINE:
        part = sock.recv(1)
        if not part:
            raise ConnectionError('peer closed')
        if part == b'\n':
            return json.loads(data.decode('utf-8'))
        data.extend(part)
    raise ValueError('frame too large')

def send_frame(sock, lock, obj):
    raw = json.dumps(obj, separators=(',', ':')).encode() + b'\n'
    with lock:
        sock.sendall(raw)

class Session:
    def __init__(self, sid, rows, cols, cwd):
        self.sid = sid
        self.master, slave = pty.openpty()
        self.lock = threading.Lock()
        self.closed = threading.Event()
        self.exit_code = None
        self.pid = os.fork()
        if self.pid == 0:
            try:
                os.close(self.master)
                os.setsid()
                fcntl.ioctl(slave, termios.TIOCSCTTY, 0)
                for fd in (0, 1, 2):
                    os.dup2(slave, fd)
                if slave > 2:
                    os.close(slave)
                os.environ.update({'TERM': 'xterm-256color', 'COLORTERM': 'truecolor'})
                os.chdir(cwd)
                os.execv('/data/data/com.termux/files/usr/bin/bash', ['bash', '-i', '--noprofile', '--norc'])
            except BaseException:
                os._exit(127)
        os.close(slave)
        self.resize(rows, cols)
        self.reader = threading.Thread(target=self._read_loop, daemon=True)
        self.reader.start()

    def resize(self, rows, cols):
        rows = max(2, min(int(rows), 300))
        cols = max(10, min(int(cols), 500))
        fcntl.ioctl(self.master, termios.TIOCSWINSZ, struct.pack('HHHH', rows, cols, 0, 0))
        return rows, cols

    def _read_loop(self):
        while not self.closed.is_set():
            try:
                ready, _, _ = select.select([self.master], [], [], 0.25)
                if not ready:
                    try:
                        pid, status = os.waitpid(self.pid, os.WNOHANG)
                        if pid:
                            self.exit_code = os.waitstatus_to_exitcode(status)
                            self.closed.set()
                            break
                    except ChildProcessError:
                        self.closed.set(); break
                    continue
                chunk = os.read(self.master, 16384)
                if not chunk:
                    break
                if self.client is not None:
                    send_frame(self.client, self.client_lock, {'event':'output','session':self.sid,'data':base64.b64encode(chunk).decode()})
            except OSError as e:
                if e.errno in (errno.EIO, errno.EBADF): break
                self.closed.set(); break
            except Exception:
                self.closed.set(); break
        self.closed.set()

    client = None
    client_lock = None

    def attach(self, sock, lock):
        self.client, self.client_lock = sock, lock

    def write(self, data):
        if self.closed.is_set(): raise RuntimeError('session closed')
        os.write(self.master, data)

    def close(self):
        if not self.closed.is_set():
            try: os.kill(self.pid, signal.SIGHUP)
            except ProcessLookupError: pass
        self.closed.set()
        try: os.close(self.master)
        except OSError: pass
        try:
            os.waitpid(self.pid, os.WNOHANG)
        except (ChildProcessError, OSError): pass

def handle(conn, token):
    lock = threading.Lock()
    session = None
    with conn:
        conn.settimeout(None)
        try:
            hello = recv_line(conn)
            supplied = hello.get('token', '')
            if not isinstance(supplied, str) or not hmac.compare_digest(supplied, token):
                send_frame(conn, lock, {'status':'DENIED'}); return
            send_frame(conn, lock, {'status':'AUTH_OK'})
            while not stop_event.is_set():
                req = recv_line(conn)
                action = req.get('action')
                if action == 'create':
                    with sessions_lock:
                        if len(sessions) >= MAX_SESSIONS:
                            send_frame(conn, lock, {'status':'ERROR','message':'session limit reached'}); continue
                        sid = os.urandom(8).hex()
                        rows, cols = int(req.get('rows',24)), int(req.get('cols',80))
                        cwd = req.get('cwd','/data/data/com.termux/files/home')
                        if not isinstance(cwd,str) or not cwd.startswith('/data/data/com.termux/files/') or '..' in cwd.split('/'):
                            send_frame(conn, lock, {'status':'ERROR','message':'invalid cwd'}); continue
                        session = Session(sid, rows, cols, cwd)
                        session.attach(conn, lock)
                        sessions[sid] = session
                    send_frame(conn, lock, {'status':'CREATED','session':sid,'pid':session.pid})
                elif action == 'input' and session and req.get('session') == session.sid:
                    data = base64.b64decode(req.get('data',''), validate=True)
                    if len(data) > 65536: raise ValueError('input too large')
                    session.write(data)
                    send_frame(conn, lock, {'status':'INPUT_OK','session':session.sid})
                elif action == 'resize' and session and req.get('session') == session.sid:
                    rows, cols = session.resize(req.get('rows',24), req.get('cols',80))
                    send_frame(conn, lock, {'status':'RESIZED','rows':rows,'cols':cols})
                elif action == 'close' and session and req.get('session') == session.sid:
                    sid = session.sid; session.close()
                    with sessions_lock: sessions.pop(sid, None)
                    send_frame(conn, lock, {'status':'CLOSED','session':sid}); return
                elif action == 'ping': send_frame(conn, lock, {'status':'PONG'})
                else: send_frame(conn, lock, {'status':'ERROR','message':'unsupported action'})
        except Exception:
            traceback.print_exc()
        finally:
            if session:
                session.close()
                with sessions_lock: sessions.pop(session.sid, None)

def main():
    p=argparse.ArgumentParser(); p.add_argument('--host',default='127.0.0.1'); p.add_argument('--port',type=int,required=True); p.add_argument('--token',required=True); a=p.parse_args()
    if a.host!='127.0.0.1' or not 1024<=a.port<=65535: p.error('loopback and valid port required')
    if len(a.token)!=64 or any(c not in '0123456789abcdef' for c in a.token): p.error('invalid token')
    srv=socket.socket(); srv.setsockopt(socket.SOL_SOCKET,socket.SO_REUSEADDR,1); srv.bind((a.host,a.port)); srv.listen(16); srv.settimeout(.5)
    print('PTY_SERVER_READY',flush=True)
    try:
        while not stop_event.is_set():
            try: conn,_=srv.accept()
            except socket.timeout: continue
            threading.Thread(target=handle,args=(conn,a.token),daemon=True).start()
    finally:
        srv.close()
        with sessions_lock:
            for s in list(sessions.values()): s.close()
if __name__=='__main__': main()
