"""Check IPTV stream URLs without exposing credentials in output."""
import re
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit

TOOL_ID = "iptv_checker"
TOOL_NAME = "فاحص IPTV"
TOOL_DESCRIPTION = "فحص روابط قائمة IPTV مع إخفاء بيانات الدخول"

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
        if parts.username or parts.password:
            host = "***@" + host
        query = []
        for key, item in parse_qsl(parts.query, keep_blank_values=True):
            secret = any(word in key.lower() for word in ("pass", "pwd", "token", "auth", "key", "user", "secret", "session"))
            query.append((key, "***" if secret else item))
        path = parts.path
        segments = path.split("/")
        for index, segment in enumerate(segments):
            if segment.lower() in ("live", "movie", "series") and index + 2 < len(segments):
                segments[index + 1] = "***"
                segments[index + 2] = "***"
                break
        path = "/".join(segments)
        return urlunsplit((parts.scheme, host, path, urlencode(query), ""))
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
                request = urllib.request.Request(url, headers={"User-Agent": "Termux-Toolbox-QuickTools/1.0"}, headers=None)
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
    selected = entries if options.get("mode") == "full" else entries[:max(1, min(int(options.get("sample_size", 50)), 500))]
    results = [None] * len(selected)
    workers = max(1, min(int(options.get("threads", 20)), 20))
    timeout = max(1, min(int(options.get("timeout", 8)), 60))
    with ThreadPoolExecutor(max_workers=workers) as pool:
        jobs = {pool.submit(check, url, timeout): index for index, (_, url) in enumerate(selected)}
        for future in as_completed(jobs):
            index = jobs[future]
            try:
                results[index] = future.result()
            except Exception:
                results[index] = (False, 0)
    lines, good = [], 0
    for (name, url), result in zip(selected, results):
        ok, status = result or (False, 0)
        good += int(ok)
        lines.append("{} [{}] {} — {}".format("متاح" if ok else "غير متاح", status or "-", name, mask_url(url)))
    summary = "تم فحص {} من {} قناة؛ المتاح: {}، غير المتاح: {}".format(len(selected), total, good, len(selected) - good)
    return {"summary": summary, "output": "\n".join(lines)}
