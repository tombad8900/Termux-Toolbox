(function () {
'use strict';
const sessions=new Map(),root=document.getElementById('terminal-root'),errorBox=document.getElementById('boot-error');
function encodeBase64(value){
 const bytes=new TextEncoder().encode(value);let binary='';
 for(let offset=0;offset<bytes.length;offset+=0x8000)
  binary+=String.fromCharCode.apply(null,bytes.subarray(offset,Math.min(offset+0x8000,bytes.length)));
 return btoa(binary);
}
function decodeBase64(value){
 const binary=atob(value),bytes=new Uint8Array(binary.length);
 for(let i=0;i<binary.length;i++)bytes[i]=binary.charCodeAt(i);
 return bytes;
}
function notifyResize(id,term){
 if(window.NativeTerminal&&term.cols>0&&term.rows>0)window.NativeTerminal.onResize(id,term.rows,term.cols);
}
function fitOne(id,item){
 if(!item||!item.fit)return;
 try{item.fit.fit();notifyResize(id,item.term);}catch(_){}
}
window.ToolboxTerminal={
 ready:function(){return !!(window.Terminal&&window.FitAddon&&window.FitAddon.FitAddon);},
 createSession:function(id){
  if(sessions.has(id)||!this.ready())return;
  const panel=document.createElement('div');panel.className='terminal-session';root.appendChild(panel);
  const term=new window.Terminal({
   cursorBlink:true,convertEol:false,scrollback:6000,fontSize:13,fontFamily:'monospace',
   theme:{background:'#0b1220',foreground:'#e5e7eb',cursor:'#f8fafc',cursorAccent:'#0b1220',
    selectionBackground:'#334155',black:'#111827',red:'#f87171',green:'#4ade80',yellow:'#facc15',
    blue:'#60a5fa',magenta:'#c084fc',cyan:'#22d3ee',white:'#e5e7eb',brightBlack:'#64748b',
    brightRed:'#fca5a5',brightGreen:'#86efac',brightYellow:'#fde68a',brightBlue:'#93c5fd',
    brightMagenta:'#d8b4fe',brightCyan:'#67e8f9',brightWhite:'#ffffff'}
  });
  const fit=new window.FitAddon.FitAddon();term.loadAddon(fit);term.open(panel);
  const item={term:term,fit:fit,panel:panel};sessions.set(id,item);
  term.onData(data=>{
   if(window.NativeTerminal)window.NativeTerminal.sendInput(id,encodeBase64(data));
  });
  term.onResize(size=>{if(window.NativeTerminal)window.NativeTerminal.onResize(id,size.rows,size.cols);});
  fitOne(id,item);term.focus();
 },
 write:function(id,encoded){const item=sessions.get(id);if(item)item.term.write(decodeBase64(encoded));},
 activeSessionId:null,
 activate:function(id){
  this.activeSessionId=id;
  sessions.forEach((item,key)=>item.panel.classList.toggle('active',key===id));
  const item=sessions.get(id);if(item){
   fitOne(id,item);item.term.refresh(0,item.term.rows-1);item.term.focus();
   if(window.NativeTerminal&&window.NativeTerminal.requestKeyboard)
    window.NativeTerminal.requestKeyboard();
  }
 },
 sendText:function(id,value){const item=sessions.get(id);if(item&&window.NativeTerminal)window.NativeTerminal.sendInput(id,encodeBase64(value));},
 copyBuffer:function(id){
  const item=sessions.get(id);if(!item||!window.NativeTerminal)return false;
  const buffer=item.term.buffer.active,lines=[];
  const end=buffer.baseY+buffer.length;
  const start=Math.max(0,end-6000);
  for(let i=start;i<end;i++){
   const line=buffer.getLine(i);if(line)lines.push(line.translateToString(true));
  }
  const text=lines.join('\n').replace(/\s+$/,'');
  if(!text)return false;
  window.NativeTerminal.copyTerminalText(id,text);
  return true;
 },
 removeSession:function(id){const item=sessions.get(id);if(item){item.term.dispose();item.panel.remove();sessions.delete(id);}},
 fitAll:function(){sessions.forEach((item,id)=>fitOne(id,item));}
};
if(!window.ToolboxTerminal.ready()){
 errorBox.style.display='block';errorBox.textContent='تعذر تحميل مكونات محاكي الطرفية المحلية.';
}else{
 window.addEventListener('resize',()=>window.setTimeout(()=>window.ToolboxTerminal.fitAll(),80));
 if(window.visualViewport)window.visualViewport.addEventListener('resize',()=>window.setTimeout(()=>window.ToolboxTerminal.fitAll(),100));
}
})();
