"""Check IPTV stream URLs without exposing credentials in output."""
import re
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from urllib.parse import urlsplit, urlunsplit

TOOL_ID = "iptv_checker"
TOOL_NAME = "فاحص IPTV"
TOOL_DESCRIPTION = "فحص روابط قائمة IPTV مع إخفاء بيانات الدخول"
TOOL_SETTINGS = [
 {"key":"mode","label":"وضع الفحص","type":"choice","options":["عينة سريعة","فحص كامل"],"values":["sample","full"],"default":"sample"},
 {"key":"sample_size","label":"عدد القنوات في العينة","type":"number","default":50,"min":1,"max":500},
 {"key":"threads","label":"الاتصالات المتزامنة","type":"number","default":20,"min":1,"max":20},
 {"key":"timeout","label":"مهلة الاتصال بالثواني","type":"number","default":8,"min":1,"max":60}
]

def parse_m3u(text):
    items, title = [], ""
    for line in (value.strip() for value in text.splitlines()):
        if line.startswith("#EXTINF"):
            title = line.split(",", 1)[-1].strip()
        elif line and not line.startswith("#") and line.lower().startswith(("http://", "https://")):
            items.append((title or "Channel", line))
            title = ""
    return items

def mask_url(value):
    try:
        parts = urlsplit(value.strip())
        host = parts.hostname or ""
        if parts.port:
            host += ":" + str(parts.port)
        # IPTV credentials may be embedded in userinfo, path segments or query values.
        # Keep only the server origin; never echo any credential-bearing URL component.
        return urlunsplit((parts.scheme, host, "/[مسار مخفي]" if parts.path else "", "", ""))
    except Exception:
        return "[رابط مخفي]"

def check(url, timeout):
    request = urllib.request.Request(url, headers={"User-Agent": "Termux-Toolbox-QuickTools/1.0"}, method="HEAD")
    try:
        with urllib.request.urlopen(request, timeout=timeout) as response:
            return response.status < 400, response.status
    except urllib.error.HTTPError as error:
        if error.code in (403, 405, 501):
            try:
                request = urllib.request.Request(url, headers={"User-Agent": "Termux-Toolbox-QuickTools/1.0"})
                with urllib.request.urlopen(request, timeout=timeout) as response:
                    return response.status < 400, response.status
            except Exception:
                pass
        return False, error.code
    except Exception:
        return False, 0

def run(raw, options):
    entries = parse_m3u(raw)
    if not entries:
        raise ValueError("لم أجد روابط قنوات في قائمة M3U")
    total = len(entries)
    settings = options.get("settings", {})
    selected = entries if settings.get("mode", "sample") == "full" else entries[:max(1, min(int(settings.get("sample_size", 50)), 500))]
    results = [None] * len(selected)
    workers = max(1, min(int(settings.get("threads", 20)), 20))
    timeout = max(1, min(int(settings.get("timeout", 8)), 60))
    with ThreadPoolExecutor(max_workers=workers) as pool:
        jobs = {pool.submit(check, url, timeout): index for index, (_, url) in enumerate(selected)}
        for future in as_completed(jobs):
            index = jobs[future]
            try:
                results[index] = future.result()
            except Exception:
                results[index] = (False, 0)
    lines, good = [], 0
    for index, (name, url) in enumerate(selected):
        ok, status = results[index] or (False, 0)
        good += int(ok)
        lines.append("{} [{}] قناة {} — {}".format("متاح" if ok else "غير متاح", status or "-", index + 1, mask_url(url)))
    summary = "تم فحص {} من {} قناة؛ المتاح: {}، غير المتاح: {}".format(len(selected), total, good, len(selected) - good)
    return {"summary": summary, "output": "\n".join(lines)}
