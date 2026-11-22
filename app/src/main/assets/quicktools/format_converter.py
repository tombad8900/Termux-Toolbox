"""Convert M3U, JSON, CSV and plain text."""
import csv
import io
import json

TOOL_ID = "format_converter"
TOOL_NAME = "محول الصيغ"
TOOL_DESCRIPTION = "تحويل M3U وJSON وCSV والنص"

def parse_m3u(text):
    rows, title = [], ""
    for line in (value.strip() for value in text.splitlines()):
        if line.startswith("#EXTINF"):
            title = line.split(",", 1)[-1].strip()
        elif line and not line.startswith("#"):
            rows.append({"name": title or "Channel", "url": line})
            title = ""
    return rows

def run(raw, options):
    source = raw.lstrip()
    if source.startswith("#EXTM3U") or "#EXTINF" in source[:1000]:
        rows = parse_m3u(raw)
    else:
        try:
            value = json.loads(raw)
            rows = value if isinstance(value, list) else [value]
        except Exception:
            rows = list(csv.DictReader(io.StringIO(raw)))
            if not rows:
                rows = [{"text": line} for line in raw.splitlines() if line.strip()]
    target = options.get("target", "json")
    if target == "json":
        output = json.dumps(rows, ensure_ascii=False, indent=2)
    elif target == "txt":
        output = "\n".join(" | ".join("{}: {}".format(key, value) for key, value in row.items())
                           if isinstance(row, dict) else str(row) for row in rows)
    elif target == "csv":
        if not rows or not all(isinstance(row, dict) for row in rows):
            raise ValueError("لا يمكن تحويل هذا المحتوى إلى CSV")
        fields = list(dict.fromkeys(key for row in rows for key in row))
        stream = io.StringIO()
        writer = csv.DictWriter(stream, fieldnames=fields, extrasaction="ignore")
        writer.writeheader()
        writer.writerows(rows)
        output = stream.getvalue()
    else:
        raise ValueError("صيغة التحويل غير مدعومة")
    return {"summary": "تم تحويل {} سجل إلى {}".format(len(rows), target.upper()), "output": output}
