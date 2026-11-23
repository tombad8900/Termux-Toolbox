"""Check unique HTTP(S) links from arbitrary text."""
import re
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from urllib.parse import urlsplit, urlunsplit

TOOL_ID = "link_checker"
TOOL_NAME = "فاحص الروابط"
TOOL_DESCRIPTION = "فحص الروابط واكتشاف غير المتاح منها"
TOOL_SETTINGS = [
 {"key":"mode","label":"وضع الفحص","type":"choice","options":["عينة سريعة","فحص كامل"],"values":["sample","full"],"default":"sample"},
 {"key":"sample_size","label":"عدد الروابط في العينة","type":"number","default":50,"min":1,"max":500},
 {"key":"threads","label":"الاتصالات المتزامنة","type":"number","default":20,"min":1,"max":20},
 {"key":"timeout","label":"مهلة الاتصال بالثواني","type":"number","default":8,"min":1,"max":60}
]

def mask_url(value):
    try:
        parts = urlsplit(value)
        host = parts.hostname or ""
        if ":" in host and not host.startswith("["):
            host = "[" + host + "]"
        if parts.port:
            host += ":" + str(parts.port)
        # Do not expose userinfo, path segments, query values, or fragments.
        suffix = "/[مسار مخفي]" if parts.path or parts.query else ""
        return urlunsplit((parts.scheme, host, suffix, "", ""))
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
    urls = list(dict.fromkeys(value.rstrip("),.;]}،") for value in re.findall(r"https?://\S+", raw, re.I)))
    if not urls:
        raise ValueError("لم أجد روابط HTTP أو HTTPS")
    total = len(urls)
    settings = options.get("settings", {})
    selected = urls if settings.get("mode", "sample") == "full" else urls[:max(1, min(int(settings.get("sample_size", 50)), 500))]
    results = [None] * len(selected)
    workers = max(1, min(int(settings.get("threads", 20)), 20))
    timeout = max(1, min(int(settings.get("timeout", 8)), 60))
    with ThreadPoolExecutor(max_workers=workers) as pool:
        jobs = {pool.submit(check, url, timeout): index for index, url in enumerate(selected)}
        for future in as_completed(jobs):
            index = jobs[future]
            try:
                results[index] = future.result()
            except Exception:
                results[index] = (False, 0)
    lines, good = [], 0
    for url, result in zip(selected, results):
        ok, status = result or (False, 0)
        good += int(ok)
        lines.append("{} [{}] {}".format("متاح" if ok else "غير متاح", status or "-", mask_url(url)))
    summary = "تم فحص {} من {} رابط؛ المتاح: {}، غير المتاح: {}".format(len(selected), total, good, len(selected) - good)
    return {"summary": summary, "output": "\n".join(lines)}
