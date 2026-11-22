import os
import pty
import select
import shutil
import subprocess
import tempfile
import time

SETSID = '/data/data/com.termux/files/usr/bin/setsid'
if not os.path.exists(SETSID):
    SETSID = shutil.which('setsid') or ''
assert SETSID, 'SETSID_NOT_FOUND'
BASH = '/data/data/com.termux/files/usr/bin/bash'

class Session:
    def __init__(self, name, cwd):
        self.name = name
        self.master = None
        self.slave = None
        self.proc = None
        self.closed = False
        self.master, self.slave = pty.openpty()
        env = os.environ.copy()
        env['TERM'] = 'xterm-256color'
        env['PS1'] = '__' + name + '_PROMPT__'
        env['PROMPT_COMMAND'] = ''
        try:
            self.proc = subprocess.Popen(
                [SETSID, '-c', BASH, '--noprofile', '--norc', '-i'],
                stdin=self.slave,
                stdout=self.slave,
                stderr=self.slave,
                close_fds=True,
                start_new_session=True,
                cwd=cwd,
                env=env
            )
            os.close(self.slave)
            self.slave = None
            self.prompt = ('__' + name + '_PROMPT__').encode()
            self.read(self.prompt)
            self.send('stty -echo')
            self.read(self.prompt)
        except BaseException:
            self.close()
            raise

    def read(self, needle, timeout=8):
        data = b''
        deadline = time.time() + timeout
        target = needle.replace(bytes([13, 10]), bytes([10]))
        while time.time() < deadline:
            ready, _, _ = select.select([self.master], [], [], 0.2)
            if ready:
                try:
                    chunk = os.read(self.master, 8192)
                except OSError:
                    break
                if not chunk:
                    break
                data += chunk
                normalized = data.replace(bytes([13, 10]), bytes([10]))
                if target in normalized:
                    return data
        raise RuntimeError(
            self.name + ' missing ' + repr(needle) +
            ' output=' + repr(data[-800:])
        )

    def send(self, command):
        os.write(self.master, command.encode() + bytes([10]))

    def send_command(self, command, marker):
        marker_bytes = marker.encode()
        # Marker contains only fixed uppercase letters and underscores.
        payload = command.encode() + b"; printf '%s\\n' '" + marker_bytes + b"'" + bytes([10])
        os.write(self.master, payload)
        return marker_bytes + bytes([10])

    def command(self, command, marker):
        return self.read(self.send_command(command, marker))

    def close(self):
        if self.closed:
            return
        self.closed = True
        if self.master is not None:
            try:
                os.close(self.master)
            except OSError:
                pass
            self.master = None
        if self.slave is not None:
            try:
                os.close(self.slave)
            except OSError:
                pass
            self.slave = None
        if self.proc is not None and self.proc.poll() is None:
            self.proc.terminate()
            try:
                self.proc.wait(timeout=3)
            except subprocess.TimeoutExpired:
                self.proc.kill()
                self.proc.wait(timeout=3)

tmpdir = tempfile.mkdtemp(prefix='termux-pty-session-')
session_a = None
session_b = None
try:
    home = os.path.realpath(os.path.expanduser('~'))
    temp_path = os.path.realpath(tmpdir)
    session_a = Session('A', home)
    session_b = Session('B', temp_path)

    output_a = session_a.command('pwd -P', 'A_PWD_DONE')
    output_b = session_b.command('pwd -P', 'B_PWD_DONE')
    normalized_a = output_a.replace(bytes([13, 10]), bytes([10]))
    normalized_b = output_b.replace(bytes([13, 10]), bytes([10]))

    assert home.encode() in normalized_a, 'SESSION_A_CWD_WRONG'
    assert temp_path.encode() in normalized_b, 'SESSION_B_CWD_WRONG'
    assert b'B_PWD_DONE' not in normalized_a, 'SESSION_OUTPUT_CROSSED_A'
    assert b'A_PWD_DONE' not in normalized_b, 'SESSION_OUTPUT_CROSSED_B'
    print('PTY_TWO_SESSIONS_CREATED')
    print('PTY_SESSION_CWD_ISOLATION_OK')

    marker_a = session_a.send_command(
        "sleep 0.4; printf ONLY_A", 'ONLY_A_DONE'
    )
    marker_b = session_b.send_command(
        "sleep 0.1; printf ONLY_B", 'ONLY_B_DONE'
    )
    output_b = session_b.read(marker_b)
    output_a = session_a.read(marker_a)

    assert b'ONLY_A' in output_a, 'SESSION_A_OUTPUT_MISSING'
    assert b'ONLY_B' not in output_a, 'SESSION_A_OUTPUT_MIXED'
    assert b'ONLY_B' in output_b, 'SESSION_B_OUTPUT_MISSING'
    assert b'ONLY_A' not in output_b, 'SESSION_B_OUTPUT_MIXED'
    print('PTY_SESSION_CONCURRENT_OUTPUT_ISOLATION_OK')

    session_a.close()
    assert session_a.proc.poll() is not None, 'SESSION_A_NOT_CLOSED'
    output_b = session_b.command(
        'printf B_STILL_ALIVE', 'B_ALIVE_DONE'
    )
    assert b'B_STILL_ALIVE' in output_b, 'SESSION_B_DIED_WITH_A'
    print('PTY_SESSION_INDEPENDENT_CLOSE_OK')
    print('PTY_MULTIPLE_SESSIONS_TEST_PASSED')
finally:
    if session_b is not None:
        session_b.close()
    if session_a is not None:
        session_a.close()
    shutil.rmtree(tmpdir, ignore_errors=True)
    assert not os.path.exists(tmpdir), 'TEMP_DIRECTORY_CLEANUP_FAILED'
    print('PTY_TEMP_DIRECTORY_CLEANUP_OK')
