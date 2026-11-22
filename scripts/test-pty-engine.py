import base64, json, os, select, socket, subprocess, sys, tempfile, time
SERVER='app/src/main/assets/termux-pty-server.py'; TOKEN='a'*64

def send(s,o): s.sendall(json.dumps(o,separators=(',',':')).encode()+b'\n')
def recv(s,timeout=4):
    end=time.time()+timeout; data=b''
    while time.time()<end:
        ready,_,_=select.select([s],[],[],max(0,end-time.time()))
        if not ready: break
        b=s.recv(1)
        if not b: raise RuntimeError('socket closed')
        if b==b'\n': return json.loads(data.decode())
        data+=b
    raise TimeoutError('response timeout; partial='+repr(data[-200:]))
def connect(port):
    s=socket.create_connection(('127.0.0.1',port),timeout=3); s.settimeout(None); send(s,{'token':TOKEN}); assert recv(s)['status']=='AUTH_OK'; return s
def wait_output(s,needle,timeout=6):
    end=time.time()+timeout; seen=b''
    while time.time()<end:
        obj=recv(s,max(.2,end-time.time()))
        if obj.get('event')=='output': seen+=base64.b64decode(obj['data'])
        elif obj.get('status') in ('INPUT_OK','RESIZED'): pass
        if needle in seen: return seen
    raise AssertionError('missing '+repr(needle)+' in '+repr(seen[-1000:]))
def command(s,sid,cmd):
    send(s,{'action':'input','session':sid,'data':base64.b64encode((cmd+'\n').encode()).decode()})
    return wait_output(s, b'__DONE__', 8)

with tempfile.TemporaryDirectory() as d:
    port_sock=socket.socket(); port_sock.bind(('127.0.0.1',0)); port=port_sock.getsockname()[1]; port_sock.close()
    proc=subprocess.Popen([sys.executable,SERVER,'--host','127.0.0.1','--port',str(port),'--token',TOKEN],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True)
    try:
        for _ in range(50):
            try: s=connect(port); break
            except OSError: time.sleep(.1)
        else: raise RuntimeError('server did not start')
        print('PTY_SERVER_START_AND_AUTH_OK')
        send(s,{'action':'create','rows':24,'cols':80,'cwd':os.path.expanduser('~')}); created=recv(s); assert created['status']=='CREATED'; sid=created['session']
        print('PTY_SESSION_CREATE_OK')
        send(s,{'action':'input','session':sid,'data':base64.b64encode(b"printf '__INTERACTIVE_OK__\\n'\n").decode()})
        out=wait_output(s,b'__INTERACTIVE_OK__',8); print('PTY_INTERACTIVE_INPUT_OUTPUT_OK')
        send(s,{'action':'input','session':sid,'data':base64.b64encode(b"stty -echo; stty size; printf '__SIZE_DONE__\\n'\n").decode()})
        out=wait_output(s,b'__SIZE_DONE__',8); assert b'24 80' in out,repr(out[-500:]); print('PTY_INITIAL_SIZE_OK')
        send(s,{'action':'resize','session':sid,'rows':41,'cols':117}); resized=recv(s); assert resized['status']=='RESIZED'
        send(s,{'action':'input','session':sid,'data':base64.b64encode(b"stty size; printf '__RESIZE_DONE__\\n'\n").decode()})
        out=wait_output(s,b'__RESIZE_DONE__',8); assert b'41 117' in out,repr(out[-500:]); print('PTY_RESIZE_OK')
        send(s,{'action':'input','session':sid,'data':base64.b64encode(b"sleep 30\n").decode()}); time.sleep(.3)
        send(s,{'action':'input','session':sid,'data':base64.b64encode(b'\x03').decode()})
        send(s,{'action':'input','session':sid,'data':base64.b64encode(b"printf '__CTRL_C_OK__\\n'\n").decode()})
        out=wait_output(s,b'__CTRL_C_OK__',8); print('PTY_CTRL_C_OK')
        send(s,{'action':'create','rows':30,'cols':90,'cwd':os.path.expanduser('~')}); second=recv(s); assert second['status']=='CREATED'; sid2=second['session']
        send(s,{'action':'input','session':sid2,'data':base64.b64encode(b"printf '__SESSION_TWO__\\n'\n").decode()})
        wait_output(s,b'__SESSION_TWO__',8); print('PTY_MULTI_SESSION_OK')
        send(s,{'action':'close','session':sid2}); assert recv(s)['status']=='CLOSED'; print('PTY_SESSION_CLOSE_OK')
        send(s,{'action':'close','session':sid}); assert recv(s)['status']=='CLOSED'; print('PTY_ALL_TESTS_PASSED')
        s.close()
    finally:
        proc.terminate()
        try:
            server_log, _ = proc.communicate(timeout=3)
        except subprocess.TimeoutExpired:
            proc.kill()
            server_log, _ = proc.communicate()
        print('===== PTY SERVER LOG =====')
        print(server_log or '<empty>')
