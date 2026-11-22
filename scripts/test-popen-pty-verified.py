import fcntl, os, pty, select, shutil, struct, subprocess, termios, time
setsid='/data/data/com.termux/files/usr/bin/setsid'
if not os.path.exists(setsid): setsid=shutil.which('setsid') or ''
assert setsid, 'SETSID_NOT_FOUND'
master, slave=pty.openpty()
def set_size(fd, rows, cols): fcntl.ioctl(fd,termios.TIOCSWINSZ,struct.pack('HHHH',rows,cols,0,0))
set_size(slave,24,80)
env=os.environ.copy(); env['TERM']='xterm-256color'; env['PS1']='__PTY_PROMPT__'; env['PROMPT_COMMAND']=''
p=subprocess.Popen([setsid,'-c','/data/data/com.termux/files/usr/bin/bash','--noprofile','--norc','-i'],stdin=slave,stdout=slave,stderr=slave,close_fds=True,start_new_session=True,cwd=os.path.expanduser('~'),env=env)
os.close(slave)
def read_until(needle,timeout=8):
 data=b''; end=time.time()+timeout
 while time.time()<end:
  ready,_,_=select.select([master],[],[],.2)
  if ready:
   try: chunk=os.read(master,8192)
   except OSError: break
   if not chunk: break
   data+=chunk
   if needle in data.replace(b'\r\n',b'\n'): return data
 raise RuntimeError('missing '+repr(needle)+'; output='+repr(data[-1200:]))
try:
 read_until(b'__PTY_PROMPT__')
 os.write(master,b'stty -echo\n')
 # stty -echo suppresses subsequent command echo; wait for next prompt.
 read_until(b'__PTY_PROMPT__')
 def command(cmd,marker):
  if isinstance(cmd,str): cmd=cmd.encode()
  if isinstance(marker,str): marker=marker.encode()
  os.write(master,cmd+b"; printf '"+marker+b"\\n'\n")
  return read_until(marker+b'\n')
 out=command('stty size','INITIAL_SIZE_DONE')
 print('INITIAL_SIZE_OUTPUT='+repr(out[-400:]))
 assert b'24 80' in out.replace(b'\r\n',b'\n'), 'INITIAL_SIZE_NOT_24x80'
 print('PTY_INITIAL_SIZE_OK')
 set_size(master,41,117)
 out=command('stty size','RESIZE_DONE')
 print('RESIZED_SIZE_OUTPUT='+repr(out[-400:]))
 assert b'41 117' in out.replace(b'\r\n',b'\n'), 'PTY_RESIZE_NOT_APPLIED'
 print('PTY_RESIZE_OK')
 os.write(master,b'sleep 20\n'); time.sleep(.5); os.write(master,b'\x03')
 prompt=read_until(b'__PTY_PROMPT__',8)
 print('CTRL_C_PROMPT_OUTPUT='+repr(prompt[-400:]))
 out=command("printf 'AFTER_INTERRUPT'",'AFTER_INTERRUPT')
 print('CTRL_C_RECOVERY_OUTPUT='+repr(out[-400:]))
 assert b'AFTER_INTERRUPT' in out, 'SHELL_DID_NOT_RECOVER_AFTER_CTRL_C'
 print('PTY_CTRL_C_SESSION_SURVIVED')
 print('VERIFIED_POPEN_PTY_TEST_PASSED')
finally:
 try: os.close(master)
 except OSError: pass
 if p.poll() is None: p.terminate()
 try: p.wait(timeout=3)
 except subprocess.TimeoutExpired: p.kill(); p.wait(timeout=3)
