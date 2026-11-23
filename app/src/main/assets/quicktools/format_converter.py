"""Loss-aware conversion for IPTV M3U, JSON, CSV and text."""
import csv
import io
import json
import re

TOOL_ID = "format_converter"
TOOL_NAME = "محول الصيغ"
TOOL_DESCRIPTION = "تحويل قوائم IPTV بصيغة M3U وJSON وCSV والنص"
TOOL_SETTINGS = [{"key":"target","label":"صيغة الإخراج","type":"choice","options":["M3U","JSON","CSV","TXT"],"values":["m3u","json","csv","txt"],"default":"m3u"}]

def _safe(value):
    return str(value).replace("\r", " ").replace("\n", " ").strip()

def parse_m3u(text):
    records, pending, raw_lines = [], [], []
    header = "#EXTM3U"
    current_extinf = None
    for raw in text.lstrip("\ufeff").splitlines():
        line = raw.strip()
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
            extinf = current_extinf or "#EXTINF:-1,Channel"
            title = extinf.split(",", 1)[1].strip() if "," in extinf else ""
            attrs = {m.group(1): m.group(2) for m in
                     re.finditer(r'([A-Za-z0-9_-]+)="([^"]*)"', extinf)}
            records.append({
                "name": title or attrs.get("tvg-name") or "Channel",
                "url": line,
                "duration": extinf[len("#EXTINF:"):].split(",", 1)[0].strip(),
                "attributes": attrs,
                "extinf": extinf,
                "directives": list(pending),
                "raw_lines": list(raw_lines),
                "_m3u_header": header,
                **({"group": attrs["group-title"]} if "group-title" in attrs else {}),
            })
            pending, raw_lines, current_extinf = [], [], None
    if current_extinf is not None:
        pending.append(current_extinf)
    for record in records:
        record["_m3u_trailing"] = list(pending)
    return {"_m3u_header": header, "channels": records, "_m3u_trailing": pending}

def _read(raw):
    source = raw.lstrip("\ufeff").lstrip()
    first_line = next((line.strip() for line in source.splitlines() if line.strip()), "")
    if first_line.startswith("#EXTM3U") or first_line.startswith("#EXTINF:"):
        parsed = parse_m3u(raw)
        return parsed["channels"], parsed
    try:
        value = json.loads(raw)
        if isinstance(value, dict) and isinstance(value.get("channels"), list):
            return value["channels"], value
        return (value if isinstance(value, list) else [value]), {}
    except (ValueError, TypeError):
        rows = list(csv.DictReader(io.StringIO(raw)))
        if rows:
            for row in rows:
                for key in ("attributes", "directives", "raw_lines"):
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
    header = metadata.get("_m3u_header") or (rows[0].get("_m3u_header") if isinstance(rows[0], dict) else None) or "#EXTM3U"
    lines = [_safe(header) or "#EXTM3U"]
    for index, row in enumerate(rows, 1):
        if not isinstance(row, dict):
            raise ValueError("بيانات القناة رقم {} ليست سجلًا صالحًا".format(index))
        raw_url = str(row.get("url", ""))
        if "\n" in raw_url or "\r" in raw_url:
            raise ValueError("رابط القناة يحتوي على أسطر غير مسموحة")
        url = _safe(raw_url)
        if not url:
            raise ValueError("القناة رقم {} لا تحتوي رابطًا صالحًا".format(index))
        raw_lines = row.get("raw_lines")
        if (isinstance(raw_lines, list) and raw_lines and
                all(isinstance(x, str) and x.startswith("#") and "\n" not in x and "\r" not in x for x in raw_lines) and
                any(x.startswith("#EXTINF:") for x in raw_lines)):
            lines.extend(_safe(x) for x in raw_lines)
            lines.append(url)
            continue
        extinf = row.get("extinf")
        if not (isinstance(extinf, str) and extinf.startswith("#EXTINF:") and "\n" not in extinf and "\r" not in extinf):
            duration = _safe(row.get("duration", "-1")) or "-1"
            attrs = row.get("attributes") if isinstance(row.get("attributes"), dict) else {}
            values = dict(attrs)
            aliases = {"group-title": ("group-title", "group"), "tvg-id": ("tvg-id",),
                       "tvg-name": ("tvg-name",), "tvg-logo": ("tvg-logo",)}
            for attr, keys in aliases.items():
                val = _first(row, *keys)
                if val:
                    values.setdefault(attr, val)
            attr_text = "".join(' {}="{}"'.format(k, _safe(v).replace('"', "'"))
                                for k, v in values.items() if re.fullmatch(r"[A-Za-z0-9_-]+", str(k)))
            title = _safe(_first(row, "name", "title", "tvg-name") or "Channel {}".format(index))
            extinf = "#EXTINF:{}{},{}".format(duration, attr_text, title)
        directives = row.get("directives", [])
        if isinstance(directives, list):
            lines.extend(_safe(x) for x in directives
                         if isinstance(x, str) and x.startswith("#") and not x.startswith("#EXTINF"))
        lines.extend((extinf, url))
    trailing = metadata.get("_m3u_trailing") or (rows[0].get("_m3u_trailing", []) if isinstance(rows[0], dict) else [])
    if isinstance(trailing, list):
        lines.extend(_safe(x) for x in trailing if isinstance(x, str) and x.startswith("#"))
    return "\n".join(lines) + "\n"

def run(raw, options):
    rows, metadata = _read(raw)
    target = options.get("settings", {}).get("target", "m3u")
    if target == "m3u":
        output = _to_m3u(rows, metadata)
    elif target == "json":
        value = ({"_m3u_header": metadata.get("_m3u_header", "#EXTM3U"),
                  "channels": rows, "_m3u_trailing": metadata.get("_m3u_trailing", [])}
                 if metadata else rows)
        output = json.dumps(value, ensure_ascii=False, indent=2)
    elif target == "csv":
        if not rows or not all(isinstance(row, dict) for row in rows):
            raise ValueError("لا يمكن تحويل هذا المحتوى إلى CSV")
        fields = list(dict.fromkeys(key for row in rows for key in row))
        stream = io.StringIO(newline="")
        writer = csv.DictWriter(stream, fieldnames=fields, extrasaction="ignore")
        writer.writeheader()
        for row in rows:
            writer.writerow({k: json.dumps(v, ensure_ascii=False) if isinstance(v, (dict, list)) else v
                             for k, v in row.items()})
        output = stream.getvalue()
    elif target == "txt":
        output = "\n".join(" | ".join("{}: {}".format(k, v) for k, v in row.items())
                           if isinstance(row, dict) else str(row) for row in rows)
    else:
        raise ValueError("صيغة التحويل غير مدعومة")
    return {"summary": "تم تحويل {} سجل إلى {}".format(len(rows), target.upper()), "output": output}
