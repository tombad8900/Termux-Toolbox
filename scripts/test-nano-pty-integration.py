#!/usr/bin/env python3
import base64, json, pathlib, secrets, shlex, socket, subprocess, sys, tempfile, threading, time

bridge=pathlib.Path('app/src/main/assets/termux-local-bridge.py').resolve()
nano=pathlib.Path('/data/data/com.termux/files/usr/bin/nano')
if not bridge.is_file() or not nano.is_file():
    raise SystemExit('BRIDGE_OR_NANO_MISSING')
tmp=pathlib.Path(tempfile.mkdtemp(prefix='toolbox-nano-',dir='/data/data/com.termux/files/usr/tmp'))
target=tmp/'nano-test.txt'
token=secrets.token_hex(32)
probe=socket.socket()
probe.bind(('127.0.0.1',0))
port=probe.getsockname()[1]
probe.close()
server=subprocess.Popen([sys.executable,str(bridge),'--port',str(port),'--token',token],
    stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
sock=None
frames=[]
condition=threading.Condition()
def reader_loop(stream):
    for line in stream:
        try: frame=json.loads(line)
        except Exception: continue
        with condition:
            frames.append(frame)
            condition.notify_all()
def output_text():
    parts=[]
    with condition:
        snapshot=list(frames)
    for frame in snapshot:
        if frame.get('event')=='output':
            try: parts.append(base64.b64decode(frame.get('data','')).decode('utf-8','replace'))
            except Exception: pass
    return ''.join(parts)
try:
    deadline=time.time()+10
    while time.time()<deadline:
        if server.poll() is not None:
            raise SystemExit('BRIDGE_EXITED:'+str(server.stdout.read()[-1500:]))
        try:
            sock=socket.create_connection(('127.0.0.1',port),timeout=1)
            break
        except OSError: time.sleep(.1)
    if sock is None: raise SystemExit('BRIDGE_START_TIMEOUT')
    sock.settimeout(None)
    stream=sock.makefile('r',encoding='utf-8')
    def send(frame):
        sock.sendall((json.dumps(frame,separators=(',',':'))+'\n').encode('utf-8'))
    send({'token':token})
    auth=json.loads(stream.readline())
    assert auth.get('status')=='AUTH_OK',auth
    print('NANO_PTY_AUTH_OK')
    send({'action':'create','cwd':str(tmp),'rows':32,'cols':100,'profile':False})
    created=json.loads(stream.readline())
    assert created.get('status')=='CREATED',created
    sid=created['session']
    threading.Thread(target=reader_loop,args=(stream,),daemon=True).start()
    def send_input(data):
        send({'action':'input','session':sid,'data':base64.b64encode(data).decode('ascii')})
    def wait_for(predicate,timeout=12,label='EXPECTED_OUTPUT'):
        end=time.time()+timeout
        while time.time()<end:
            text=output_text()
            if predicate(text): return text
            with condition: condition.wait(.12)
        raise SystemExit(label+'_TIMEOUT; tail='+repr(output_text()[-1000:]))
    wait_for(lambda s:'__TBX_'+sid+'__' in s,10,'INITIAL_SHELL_PROMPT')
    print('SHELL_PROMPT_READY')
    command='nano -- '+shlex.quote(str(target))+'\r'
    send_input(command.encode('utf-8'))
    wait_for(lambda s:'GNU nano' in s or '^G Help' in s,15,'NANO_SCREEN')
    print('REAL_GNU_NANO_SCREEN_CONFIRMED')
    send_input(b'Termux-Toolbox-Nano-Test')
    time.sleep(.3)
    send_input(b'\x0f')
    wait_for(lambda s:'Write to File:' in s or 'File Name to Write' in s or 'File Name' in s,10,'NANO_WRITE_PROMPT')
    print('NANO_WRITE_PROMPT_CONFIRMED')
    send_input(b'\r')
    deadline=time.time()+10
    while time.time()<deadline:
        if target.is_file():
            try:
                if target.read_text(encoding='utf-8').strip()=='Termux-Toolbox-Nano-Test': break
            except Exception: pass
        time.sleep(.15)
    if not target.is_file(): raise SystemExit('NANO_FILE_NOT_CREATED')
    saved=target.read_text(encoding='utf-8')
    assert saved.strip()=='Termux-Toolbox-Nano-Test',repr(saved)
    print('NANO_FILE_CONTENT_VERIFIED')
    send_input(b'\x18')
    wait_for(lambda s:s.count('__TBX_'+sid+'__')>=2,15,'RETURN_TO_SHELL_PROMPT')
    print('NANO_EXIT_RETURNED_TO_SAME_PTY_SHELL')
    send({'action':'close','session':sid})
    print('NANO_PTY_CLOSED')
finally:
    if sock:
        try: sock.close()
        except Exception: pass
    if server.poll() is None:
        server.terminate()
        try: server.wait(timeout=3)
        except subprocess.TimeoutExpired: server.kill()
    try:
        target.unlink(missing_ok=True)
        tmp.rmdir()
    except Exception: pass
