"""Check unique HTTP(S) links from arbitrary text."""
import re
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor, as_completed
from urllib.parse import parse_qsl, urlencode, urlsplit, urlunsplit

TOOL_ID = "link_checker"
TOOL_NAME = "فاحص الروابط"
TOOL_DESCRIPTION = "فحص الروابط واكتشاف غير المتاح منها"

def mask_url(value):
    try:
        parts = urlsplit(value)
        host = parts.hostname or ""
        if parts.port:
            host += ":" + str(parts.port)
        if parts.username or parts.password:
            host = "***@" + host
        query = [(key, "***" if any(x in key.lower() for x in ("pass", "pwd", "token", "auth", "key", "user", "secret")) else item)
                 for key, item in parse_qsl(parts.query, keep_blank_values=True)]
        return urlunsplit((parts.scheme, host, parts.path, urlencode(query), ""))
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
    selected = urls if options.get("mode") == "full" else urls[:max(1, min(int(options.get("sample_size", 50)), 500))]
    results = [None] * len(selected)
    workers = max(1, min(int(options.get("threads", 20)), 20))
    timeout = max(1, min(int(options.get("timeout", 8)), 60))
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
