#!/usr/bin/env python3
"""Small, isolated Quick Tools runner for Termux."""
import argparse, csv, importlib.util, io, json, re, sys, time, urllib.error, urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path
from urllib.parse import urlsplit, urlunsplit, parse_qsl, urlencode

BUILTINS = {
 "iptv_checker": ("فاحص IPTV", "فحص روابط IPTV مع إخفاء بيانات الدخول"),
 "link_checker": ("فاحص الروابط", "فحص الروابط واكتشاف غير المتاح"),
 "format_converter": ("محول الصيغ", "تحويل M3U وJSON وCSV والنص"),
 "list_cleaner": ("منظف القوائم", "إزالة الفراغات والتكرار من القوائم"),
}
SECRET_KEYS = {"password","pass","passwd","pwd","token","auth","key","api_key","username","user"}

def mask_url(url):
 try:
  p=urlsplit(url.strip()); q=[(k,"***" if any(s in k.lower() for s in ("pass","pwd","token","auth","key","user","secret","session")) else v) for k,v in parse_qsl(p.query,keep_blank_values=True)]
  host=p.hostname or ""
  if p.port: host += ":"+str(p.port)
  if p.username or p.password: host="***@"+host
  return urlunsplit((p.scheme,host,p.path,urlencode(q),""))
 except Exception: return "[رابط مخفي]"

def parse_m3u(text):
 entries=[]; title=""
 for line in (x.strip() for x in text.splitlines()):
  if line.startswith("#EXTINF"): title=line.split(",",1)[-1].strip()
  elif line and not line.startswith("#") and line.lower().startswith(("http://","https://")):
   entries.append((title or "Channel",line)); title=""
 return entries

def urls_in(text):
 return list(dict.fromkeys(x.rstrip("),.;]}،") for x in re.findall(r"https?://\S+",text,re.I)))

def check_one(url,timeout):
 req=urllib.request.Request(url,headers={"User-Agent":"Termux-Toolbox-QuickTools/1.0"},method="HEAD")
 try:
  with urllib.request.urlopen(req,timeout=timeout) as r: return (r.status<400,r.status,mask_url(url))
 except urllib.error.HTTPError as e:
  if e.code in (403,405,501):
   try:
    req=urllib.request.Request(url,headers={"User-Agent":"Termux-Toolbox-QuickTools/1.0"})
    with urllib.request.urlopen(req,timeout=timeout) as r: return (r.status<400,r.status,mask_url(url))
   except Exception: pass
  return (False,e.code,mask_url(url))
 except Exception: return (False,0,mask_url(url))

def plugins():
 root=Path(__file__).resolve().parents[2]/"tools"/"user"; found={}
 if root.is_dir():
  for path in sorted(root.glob("*.py")):
   try:
    spec=importlib.util.spec_from_file_location("quicktool_"+path.stem,path)
    mod=importlib.util.module_from_spec(spec); spec.loader.exec_module(mod)
    key=str(getattr(mod,"TOOL_ID",""))
    if re.fullmatch(r"[a-z][a-z0-9_]{1,39}",key) and callable(getattr(mod,"run",None)): found[key]=mod
   except Exception: continue
 return found

def convert(text,target):
 stripped=text.lstrip()
 if stripped.startswith("#EXTM3U") or "#EXTINF" in stripped[:1000]:
  rows=[{"name":n,"url":u} for n,u in parse_m3u(text)]
 else:
  try:
   obj=json.loads(text); rows=obj if isinstance(obj,list) else [obj]
  except Exception:
   rows=list(csv.DictReader(io.StringIO(text)))
   if not rows: raise ValueError("لم أتعرف على صيغة الإدخال")
 if target=="json": return json.dumps(rows,ensure_ascii=False,indent=2)
 if target=="txt":
  if rows and isinstance(rows[0],dict): return "\n".join(" | ".join(f"{k}: {v}" for k,v in row.items()) for row in rows)
  return "\n".join(map(str,rows))
 if not rows or not all(isinstance(x,dict) for x in rows): raise ValueError("CSV يحتاج إلى بيانات على شكل حقول")
 out=io.StringIO(); writer=csv.DictWriter(out,fieldnames=list(dict.fromkeys(k for row in rows for k in row)))
 writer.writeheader(); writer.writerows(rows); return out.getvalue()

def main():
 p=argparse.ArgumentParser(); p.add_argument("--tool",default="list_cleaner"); p.add_argument("--list-tools",action="store_true")
 p.add_argument("--timeout",type=int,default=8); p.add_argument("--threads",type=int,default=20)
 p.add_argument("--mode",choices=("sample","full"),default="sample"); p.add_argument("--sample-size",type=int,default=50)
 p.add_argument("--target",choices=("json","csv","txt"),default="json"); a=p.parse_args()
 user=plugins()
 if a.list_tools:
  data=[{"id":k,"name":v[0],"description":v[1]} for k,v in BUILTINS.items()]
  data += [{"id":k,"name":getattr(m,"TOOL_NAME",k),"description":getattr(m,"TOOL_DESCRIPTION","")} for k,m in user.items()]
  print(json.dumps(data,ensure_ascii=False)); return 0
 start=time.monotonic()
 try:
  raw=sys.stdin.read()
  if a.tool in user and a.tool not in BUILTINS:
   result=user[a.tool].run(raw,vars(a))
   if not isinstance(result,dict) or "output" not in result: raise ValueError("صيغة الإضافة غير صحيحة")
   response={"ok":True,"summary":str(result.get("summary","اكتملت الأداة")),"output":str(result["output"])}
  elif a.tool=="list_cleaner":
   lines=raw.splitlines(); seen=set(); clean=[]
   for line in lines:
    value=line.strip()
    if value and not value.startswith("#") and value.casefold() not in seen: seen.add(value.casefold()); clean.append(value)
   response={"ok":True,"summary":f"تم تنظيف القائمة: {len(lines)} سطرًا ← {len(clean)} عنصرًا فريدًا","output":"\n".join(clean)+("\n" if clean else "")}
  elif a.tool=="format_converter":
   response={"ok":True,"summary":f"تم التحويل إلى {a.target.upper()}","output":convert(raw,a.target)}
  elif a.tool in ("link_checker","iptv_checker"):
   urls=[u for _,u in parse_m3u(raw)] if a.tool=="iptv_checker" else urls_in(raw); total=len(urls)
   if a.mode=="sample": urls=urls[:max(1,min(a.sample_size,500))]
   results=[None]*len(urls)
   with ThreadPoolExecutor(max_workers=max(1,min(a.threads,20))) as pool:
    jobs={pool.submit(check_one,u,max(1,min(a.timeout,60))):i for i,u in enumerate(urls)}
    for f in as_completed(jobs):
     i=jobs[f]
     try: results[i]=f.result()
     except Exception: results[i]=(False,0,mask_url(urls[i]))
   valid=sum(1 for item in results if item and item[0])
   output="\n".join(f"{'OK' if ok else 'FAIL'} [{status or '-'}] {url}" for item in results if item is not None for ok,status,url in [item])
   response={"ok":True,"summary":f"تم فحص {len(urls)} من {total} رابط؛ صالح: {valid}، غير متاح: {len(urls)-valid}","output":output}
  else: raise ValueError("الأداة غير موجودة")
  response["elapsed_ms"]=int((time.monotonic()-start)*1000); print(json.dumps(response,ensure_ascii=False)); return 0
 except Exception as exc:
  print(json.dumps({"ok":False,"summary":str(exc) if isinstance(exc,ValueError) else "تعذر تنفيذ الأداة","output":""},ensure_ascii=False)); return 1

if __name__=="__main__": raise SystemExit(main())
