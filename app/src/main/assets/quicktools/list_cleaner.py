"""Remove blank lines and duplicates while preserving order."""
TOOL_ID = "list_cleaner"
TOOL_NAME = "منظف القوائم"
TOOL_DESCRIPTION = "إزالة الفراغات والتكرار من القوائم"
TOOL_SETTINGS = []

def run(raw, options):
    lines = raw.splitlines()
    seen, cleaned = set(), []
    for line in lines:
        value = line.strip()
        if not value or value.startswith("#"):
            continue
        key = value.casefold()
        if key not in seen:
            seen.add(key)
            cleaned.append(value)
    output = "\n".join(cleaned) + ("\n" if cleaned else "")
    summary = "تم تنظيف القائمة: {} سطرًا ← {} عنصرًا فريدًا".format(len(lines), len(cleaned))
    return {"summary": summary, "output": output}
