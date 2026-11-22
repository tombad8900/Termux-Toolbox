"""Loss-aware conversion for IPTV M3U, JSON, CSV and text."""
import csv
import io
import json
import re

TOOL_ID = "format_converter"
TOOL_NAME = "محول الصيغ"
TOOL_DESCRIPTION = "تحويل قوائم IPTV بصيغة M3U وJSON وCSV والنص"

def _safe_directive(value):
    return str(value).replace("\r", " ").replace("\n", " ").strip()

def parse_m3u(text):
    records = []
    header = "#EXTM3U"
    pending = []
    current_extinf = None
    raw_lines = []
    for raw_line in text.lstrip("\ufeff").splitlines():
        line = raw_line.strip()
        if not line:
            continue
        if line.startswith("#EXTM3U"):
            header = line
        elif line.startswith("#EXTINF"):
            raw_lines.append(line)
            if current_extinf is not None:
                pending.append(current_extinf)
            current_extinf = line
        elif line.startswith("#"):
            pending.append(line)
            raw_lines.append(line)
        else:
            extinf = current_extinf or "#EXTINF:-1," + _safe_directive("Channel")
            title = extinf.split(",", 1)[1].strip() if "," in extinf else ""
            duration = extinf[len("#EXTINF:"):].split(",", 1)[0].strip()
            attrs = {}
            for match in re.finditer(r'([A-Za-z0-9_-]+)="([^"]*)"', extinf):
                attrs[match.group(1)] = match.group(2)
            record = {
                "name": title or attrs.get("tvg-name") or "Channel",
                "url": line,
                "duration": duration,
                "attributes": attrs,
                "extinf": extinf,
                "directives": list(pending),
                "raw_lines": list(raw_lines),
            }
            if "group-title" in attrs:
                record["group"] = attrs["group-title"]
            records.append(record)
            pending = []
            raw_lines = []
            current_extinf = None
    if current_extinf is not None:
        pending.append(current_extinf)
    return {"_m3u_header": header, "channels": records, "_m3u_trailing": pending}

def _records_from_input(raw):
    source = raw.lstrip("\ufeff").lstrip()
    if source.startswith("#EXTM3U") or "#EXTINF" in source[:2000]:
        parsed = parse_m3u(raw)
        return parsed["channels"], parsed
    try:
        value = json.loads(raw)
        if isinstance(value, dict) and isinstance(value.get("channels"), list):
            meta = value
            return value["channels"], meta
        return value if isinstance(value, list) else [value], {}
    except (ValueError, TypeError):
        rows = list(csv.DictReader(io.StringIO(raw)))
        if rows:
            for row in rows:
                for key in ("attributes", "directives"):
                    if key in row and row[key]:
                        try:
                            row[key] = json.loads(row[key])
                        except (ValueError, TypeError):
                            pass
            return rows, {}
        return [{"text": line} for line in raw.splitlines() if line.strip()], {}

def _first(row, *keys):
    for key in keys:
        value = row.get(key)
        if value is not None and str(value).strip():
            return str(value).strip()
    return ""

def _to_m3u(rows, metadata):
    if not isinstance(rows, list) or not rows:
        raise ValueError("لا توجد قنوات قابلة للحفظ بصيغة M3U")
    lines = [_safe_directive(metadata.get("_m3u_header", "#EXTM3U")) or "#EXTM3U"]
    for index, row in enumerate(rows, 1):
        if not isinstance(row, dict):
            raise ValueError("بيانات القناة رقم {} ليست سجلًا صالحًا".format(index))
        url = _safe_directive(row.get("url", ""))
        if not url or "\n" in url or "\r" in url:
            raise ValueError("القناة رقم {} لا تحتوي رابطًا صالحًا".format(index))
        original = row.get("extinf")
        if isinstance(original, str) and original.startswith("#EXTINF:") and "\n" not in original and "\r" not in original:
            extinf = original
        else:
            duration = _safe_directive(row.get("duration", "-1")) or "-1"
            attrs = row.get("attributes") if isinstance(row.get("attributes"), dict) else {}
            values = dict(attrs)
            aliases = {
                "group-title": ("group-title", "group"),
                "tvg-id": ("tvg-id",),
                "tvg-name": ("tvg-name",),
                "tvg-logo": ("tvg-logo",),
            }
            for attr, keys in aliases.items():
                value = _first(row, *keys)
                if value:
                    values.setdefault(attr, value)
            attr_text = "".join(' {}="{}"'.format(_safe_directive(k), _safe_directive(v).replace('"', "'"))
                                for k, v in values.items() if re.fullmatch(r"[A-Za-z0-9_-]+", str(k)))
            title = _safe_directive(_first(row, "name", "title", "tvg-name") or "Channel {}".format(index))
            extinf = "#EXTINF:{}{},{}".format(duration, attr_text, title)
        directives = row.get("directives", [])
        if isinstance(directives, list):
            lines.extend(_safe_directive(item) for item in directives
                         if isinstance(item, str) and item.startswith("#") and not item.startswith("#EXTINF"))
        lines.extend((extinf, url))
    trailing = metadata.get("_m3u_trailing", [])
    if isinstance(trailing, list):
        lines.extend(_safe_directive(item) for item in trailing if isinstance(item, str) and item.startswith("#"))
    return "\n".join(lines) + "\n"

def run(raw, options):
    rows, metadata = _records_from_input(raw)
    target = options.get("target", "m3u")
    if target == "m3u":
        output = _to_m3u(rows, metadata)
    elif target == "json":
        value = {"_m3u_header": metadata.get("_m3u_header", "#EXTM3U"),
                 "channels": rows, "_m3u_trailing": metadata.get("_m3u_trailing", [])} if metadata else rows
        output = json.dumps(value, ensure_ascii=False, indent=2)
    elif target == "txt":
        output = "\n".join(" | ".join("{}: {}".format(key, value) for key, value in row.items())
                           if isinstance(row, dict) else str(row) for row in rows)
    elif target == "csv":
        if not rows or not all(isinstance(row, dict) for row in rows):
            raise ValueError("لا يمكن تحويل هذا المحتوى إلى CSV")
        fields = list(dict.fromkeys(key for row in rows for key in row))
        stream = io.StringIO(newline="")
        writer = csv.DictWriter(stream, fieldnames=fields, extrasaction="ignore")
        writer.writeheader()
        for row in rows:
            writer.writerow({key: json.dumps(value, ensure_ascii=False) if isinstance(value, (dict, list)) else value
                             for key, value in row.items()})
        output = stream.getvalue()
    else:
        raise ValueError("صيغة التحويل غير مدعومة")
    return {"summary": "تم تحويل {} سجل إلى {}".format(len(rows), target.upper()), "output": output}
