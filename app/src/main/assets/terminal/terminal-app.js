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
// Temporary input-path diagnostics: records event metadata only, never command text.
const inputDiagnostic={entries:[],calls:0,totalChars:0,totalCR:0,totalLF:0};
let diagnosticPanel=null,diagnosticBody=null,diagnosticSummary=null;
function diagnosticNewlines(value){
 let cr=0,lf=0;
 for(let i=0;i<value.length;i++){if(value.charCodeAt(i)===13)cr++;else if(value.charCodeAt(i)===10)lf++;}
 return {cr:cr,lf:lf};
}
function renderInputDiagnostics(){
 if(!diagnosticBody)return;
 diagnosticBody.textContent=inputDiagnostic.entries.slice(-18).join('\n');
 diagnosticSummary.textContent='onData: '+inputDiagnostic.calls+' | chars: '+inputDiagnostic.totalChars+
  ' | CR: '+inputDiagnostic.totalCR+' | LF: '+inputDiagnostic.totalLF;
 diagnosticBody.scrollTop=diagnosticBody.scrollHeight;
}
function logInputDiagnostic(kind,details){
 const elapsed=Math.round(performance.now());
 inputDiagnostic.entries.push(elapsed+'ms '+kind+' '+details);
 if(inputDiagnostic.entries.length>120)inputDiagnostic.entries.shift();
 renderInputDiagnostics();
}
function setupInputDiagnostics(){
 if(diagnosticPanel)return;
 diagnosticPanel=document.createElement('section');
 diagnosticPanel.style.cssText='position:fixed;z-index:99999;left:6px;right:6px;bottom:6px;max-height:164px;padding:6px;background:rgba(2,6,23,.94);border:1px solid #64748b;border-radius:7px;color:#e2e8f0;font:11px monospace;direction:ltr;box-sizing:border-box;';
 const header=document.createElement('div');
 header.style.cssText='display:flex;align-items:center;gap:10px;margin-bottom:4px;';
 const title=document.createElement('strong');title.textContent='INPUT DIAGNOSTICS (temporary)';
 diagnosticSummary=document.createElement('span');diagnosticSummary.style.cssText='flex:1;text-align:right;color:#facc15;';
 const copy=document.createElement('button');copy.textContent='COPY';
 copy.style.cssText='border:0;border-radius:4px;padding:3px 7px;background:#1d4ed8;color:white;font-size:10px;';
 copy.addEventListener('click',()=>{if(window.NativeTerminal&&window.NativeTerminal.copyDiagnosticText){
  window.NativeTerminal.copyDiagnosticText(window.ToolboxTerminal.activeSessionId||'',
   'SUMMARY '+diagnosticSummary.textContent+'\n'+inputDiagnostic.entries.join('\n'));}});
 const clear=document.createElement('button');clear.textContent='CLEAR';
 clear.style.cssText='border:0;border-radius:4px;padding:3px 7px;background:#334155;color:white;font-size:10px;';
 clear.addEventListener('click',()=>{
  inputDiagnostic.entries=[];inputDiagnostic.calls=0;inputDiagnostic.totalChars=0;
  inputDiagnostic.totalCR=0;inputDiagnostic.totalLF=0;renderInputDiagnostics();
 });
 header.append(title,diagnosticSummary,copy,clear);
 diagnosticBody=document.createElement('pre');
 diagnosticBody.style.cssText='margin:0;max-height:112px;overflow:auto;white-space:pre-wrap;overflow-wrap:anywhere;user-select:text;';
 diagnosticPanel.append(header,diagnosticBody);document.body.appendChild(diagnosticPanel);
 document.addEventListener('paste',event=>{
  let value='';
  try{value=event.clipboardData?event.clipboardData.getData('text/plain'):'';}catch(_){}
  const nl=diagnosticNewlines(value);
  logInputDiagnostic('paste','len='+value.length+' CR='+nl.cr+' LF='+nl.lf+' target='+
   ((event.target&&event.target.tagName)||'unknown'));
 },true);
 document.addEventListener('beforeinput',event=>{
  const value=typeof event.data==='string'?event.data:'';
  const nl=diagnosticNewlines(value);
  logInputDiagnostic('beforeinput','type='+(event.inputType||'')+' dataLen='+value.length+
   ' CR='+nl.cr+' LF='+nl.lf);
 },true);
 document.addEventListener('input',event=>{
  const value=typeof event.data==='string'?event.data:'';
  const target=event.target;
  logInputDiagnostic('input','type='+(event.inputType||'')+' dataLen='+value.length+
   ' target='+((target&&target.tagName)||'unknown'));
 },true);
 document.addEventListener('compositionstart',()=>logInputDiagnostic('compositionstart',''),true);
 document.addEventListener('compositionend',event=>{
  const value=typeof event.data==='string'?event.data:'';
  logInputDiagnostic('compositionend','dataLen='+value.length);
 },true);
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
  setupInputDiagnostics();
  term.onData(data=>{
   inputDiagnostic.calls++;inputDiagnostic.totalChars+=data.length;
   const nl=diagnosticNewlines(data);inputDiagnostic.totalCR+=nl.cr;inputDiagnostic.totalLF+=nl.lf;
   logInputDiagnostic('onData','call='+inputDiagnostic.calls+' len='+data.length+
    ' CR='+nl.cr+' LF='+nl.lf);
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
