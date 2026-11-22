import fcntl, os, pty, select, struct, subprocess, termios, time
setsid='/data/data/com.termux/files/usr/bin/setsid'
if not os.path.exists(setsid):
    import shutil
    setsid=shutil.which('setsid') or ''
print('SETSID_PATH='+repr(setsid))
if not setsid:
    raise SystemExit('SETSID_NOT_FOUND')
master, slave=pty.openpty()
fcntl.ioctl(slave,termios.TIOCSWINSZ,struct.pack('HHHH',24,80,0,0))
env=os.environ.copy(); env['TERM']='xterm-256color'
p=subprocess.Popen([setsid,'-c','/data/data/com.termux/files/usr/bin/bash','--noprofile','--norc','-i'],stdin=slave,stdout=slave,stderr=slave,close_fds=True,start_new_session=True,cwd=os.path.expanduser('~'),env=env)
os.close(slave)
def read_until(needle,timeout=5):
    data=b''; end=time.time()+timeout
    while time.time()<end:
        ready,_,_=select.select([master],[],[],.25)
        if ready:
            try: chunk=os.read(master,8192)
            except OSError: break
            if not chunk: break
            data+=chunk
            if needle in data:return data
    raise RuntimeError('needle missing '+repr(needle)+'; got '+repr(data[-1000:]))
os.write(master,b"stty -echo; stty size; printf '__SIZE_ONE__\\n'\n")
out=read_until(b'__SIZE_ONE__'); print('INITIAL_OUTPUT='+repr(out[-300:]))
fcntl.ioctl(master,termios.TIOCSWINSZ,struct.pack('HHHH',41,117,0,0))
os.write(master,b"stty size; printf '__SIZE_TWO__\\n'\n")
out=read_until(b'__SIZE_TWO__'); print('RESIZED_OUTPUT='+repr(out[-300:]))
os.write(master,b'sleep 20\n'); time.sleep(.3); os.write(master,b'\x03'); os.write(master,b"printf '__AFTER_CTRL_C__\\n'\n")
out=read_until(b'__AFTER_CTRL_C__'); print('CTRL_C_OUTPUT='+repr(out[-300:]))
os.close(master); p.terminate(); p.wait(timeout=3)
print('POPEN_PTY_TEST_PASSED')
