#!/usr/bin/env python3
"""Manage user Quick Tools while keeping the original Python source untouched."""
import ast
import json
import os
import re
import shutil
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent
USER = Path(os.environ.get("QUICKTOOLS_USER_DIR", str(ROOT.parent / "user")))
BACKUPS = USER / ".backups"
ID_RE = re.compile(r"^[a-z][a-z0-9_]{1,39}$")

def load_builtin_ids():
    ids = set()
    for path in ROOT.glob("*.py"):
        if path.name in ("quicktools.py", "tool_manager.py") or path.name.startswith("_"):
            continue
        try:
            tree = ast.parse(path.read_text(encoding="utf-8"))
            for node in tree.body:
                if isinstance(node, ast.Assign):
                    for target in node.targets:
                        if isinstance(target, ast.Name) and target.id == "TOOL_ID":
                            if isinstance(node.value, ast.Constant) and isinstance(node.value.value, str):
                                ids.add(node.value.value)
        except Exception:
            continue
    return ids

def infer_metadata(code, tool_id):
    tree = ast.parse(code, filename="<tool>", mode="exec")
    values = {}
    for node in tree.body:
        if isinstance(node, ast.Assign) and isinstance(node.value, ast.Constant):
            for target in node.targets:
                if isinstance(target, ast.Name) and target.id in ("TOOL_NAME", "TOOL_DESCRIPTION", "TOOL_ICON", "TOOL_CATEGORY"):
                    values[target.id] = node.value.value
    doc = ast.get_docstring(tree) or ""
    name = values.get("TOOL_NAME")
    description = values.get("TOOL_DESCRIPTION")
    if not isinstance(name, str) or not name.strip():
        name = doc.splitlines()[0].strip() if doc.strip() else tool_id.replace("_", " ").title()
    if not isinstance(description, str) or not description.strip():
        description = "\n".join(doc.splitlines()[1:]).strip() if len(doc.splitlines()) > 1 else "أداة Python مضافة يدويًا"
    return {
        "id": tool_id,
        "name": str(name)[:80],
        "description": str(description)[:300],
        "icon": values.get("TOOL_ICON", "🧩") if isinstance(values.get("TOOL_ICON", "🧩"), str) else "🧩",
        "category": values.get("TOOL_CATEGORY", "عام") if isinstance(values.get("TOOL_CATEGORY", "عام"), str) else "عام"
    }

def metadata_path(tool_id):
    return USER / (tool_id + ".json")

def read_metadata(tool_id, code=""):
    path = metadata_path(tool_id)
    if path.is_file():
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
            if isinstance(data, dict):
                return data
        except Exception:
            pass
    try:
        return infer_metadata(code, tool_id) if code else {
            "id": tool_id, "name": tool_id.replace("_", " ").title(),
            "description": "", "icon": "🧩", "category": "عام"
        }
    except Exception:
        return {"id": tool_id, "name": tool_id, "description": "", "icon": "🧩", "category": "عام"}

def write_json_atomic(path, data):
    fd, temporary = tempfile.mkstemp(prefix=".metadata-", suffix=".json", dir=str(USER))
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as stream:
            json.dump(data, stream, ensure_ascii=False, indent=2)
            stream.write("\n")
        os.chmod(temporary, 0o600)
        os.replace(temporary, path)
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)

def backup(path, tool_id=None):
    if path.exists() and path.is_file():
        BACKUPS.mkdir(parents=True, exist_ok=True, mode=0o700)
        stamp = str(time.time_ns())
        extension = ".py" if path.name.endswith(".py.disabled") else path.suffix
        target = BACKUPS / ((tool_id or path.stem) + "-" + stamp + extension)
        shutil.copy2(path, target)
        os.chmod(target, 0o600)
        return target
    return None

def validate_source(code):
    if len(code.encode("utf-8")) > 256 * 1024:
        raise ValueError("حجم كود الأداة يتجاوز 256 كيلوبايت")
    ast.parse(code, filename="<tool>", mode="exec")

def infer_declared_settings(code):
    tree = ast.parse(code, filename="<tool>", mode="exec")
    for node in tree.body:
        if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id == "TOOL_SETTINGS" for t in node.targets):
            try:
                value = ast.literal_eval(node.value)
                if isinstance(value, list):
                    return validate_settings(json.dumps(value, ensure_ascii=False))
            except Exception:
                break
    return []

def validate_settings(raw):
    try: items = json.loads(raw or "[]")
    except Exception as exc: raise ValueError("تعريف الإعدادات ليس JSON صالحًا") from exc
    if not isinstance(items, list) or len(items) > 30: raise ValueError("الإعدادات يجب أن تكون قائمة لا تتجاوز 30 حقلًا")
    seen = set()
    for item in items:
        if not isinstance(item, dict): raise ValueError("تعريف إعداد غير صالح")
        key, label, kind = item.get("key"), item.get("label"), item.get("type", "text")
        if not isinstance(key, str) or not re.fullmatch(r"[a-z][a-z0-9_]{0,39}", key) or key in seen: raise ValueError("مفتاح إعداد غير صالح أو مكرر")
        if not isinstance(label, str) or not label.strip() or len(label) > 80: raise ValueError("اسم الإعداد مطلوب")
        if kind not in ("text", "number", "boolean", "choice"): raise ValueError("نوع إعداد غير مدعوم")
        if kind == "choice" and (not isinstance(item.get("options"), list) or not item["options"] or len(item["options"]) > 30): raise ValueError("إعداد القائمة يحتاج خيارات")
        seen.add(key)
    return items

def save_source(tool_id, code, metadata):
    if not ID_RE.fullmatch(tool_id):
        raise ValueError("معرّف الأداة غير صالح")
    validate_source(code)
    USER.mkdir(parents=True, exist_ok=True, mode=0o700)
    path = USER / (tool_id + ".py")
    disabled = USER / (tool_id + ".py.disabled")
    if path.exists():
        backup(path, tool_id)
    if disabled.exists():
        backup(disabled, tool_id)
    backup(metadata_path(tool_id), tool_id)
    fd, temporary = tempfile.mkstemp(prefix=".tool-", suffix=".py", dir=str(USER))
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="") as stream:
            stream.write(code)
        os.chmod(temporary, 0o600)
        os.replace(temporary, path)
        if disabled.exists():
            disabled.unlink()
        metadata["id"] = tool_id
        metadata.setdefault("created_at", int(time.time()))
        metadata["updated_at"] = int(time.time())
        write_json_atomic(metadata_path(tool_id), metadata)
    finally:
        if os.path.exists(temporary):
            os.unlink(temporary)

def main():
    if len(sys.argv) < 3:
        raise ValueError("أمر إدارة الأداة غير مكتمل")
    action, tool_id = sys.argv[1], sys.argv[2]
    if not ID_RE.fullmatch(tool_id):
        raise ValueError("معرّف الأداة غير صالح")
    USER.mkdir(parents=True, exist_ok=True, mode=0o700)
    path = USER / (tool_id + ".py")
    disabled = USER / (tool_id + ".py.disabled")
    builtin = tool_id in load_builtin_ids()

    if action in ("save", "replace"):
        if builtin:
            raise ValueError("لا يمكن استبدال الأداة الأصلية؛ أنشئ نسخة مستقلة")
        code = sys.stdin.read()
        validate_source(code)
        inferred = infer_metadata(code, tool_id)
        args = sys.argv[3:]
        for index, key in enumerate(("name", "description", "icon", "category")):
            if len(args) > index and args[index] != "":
                inferred[key] = args[index]
        previous = read_metadata(tool_id, path.read_text(encoding="utf-8") if path.exists() else "")
        inferred["created_at"] = previous.get("created_at", int(time.time()))
        inferred["settings"] = previous.get("settings") or infer_declared_settings(code)
        save_source(tool_id, code, inferred)
        print(json.dumps({"ok": True, "message": "تم حفظ الإضافة كما هي بعد فحص صياغة Python", "tool": inferred}, ensure_ascii=False))

    elif action == "metadata":
        if builtin:
            raise ValueError("بيانات الأداة الأصلية لا تُعدّل من مدير إضافاتي")
        if not path.exists() and not disabled.exists():
            raise ValueError("الإضافة غير موجودة")
        args = sys.argv[3:]
        if len(args) < 4:
            raise ValueError("بيانات الأداة غير مكتملة")
        current = read_metadata(tool_id, (path if path.exists() else disabled).read_text(encoding="utf-8"))
        current.update({"name": args[0][:80], "description": args[1][:300],
                        "icon": args[2][:8], "category": args[3][:40],
                        "updated_at": int(time.time())})
        if len(args) > 4: current["settings"] = validate_settings(args[4])
        backup(metadata_path(tool_id), tool_id)
        write_json_atomic(metadata_path(tool_id), current)
        print(json.dumps({"ok": True, "message": "تم تحديث بيانات الإضافة"}, ensure_ascii=False))

    elif action == "duplicate":
        if builtin:
            source = ROOT / next((p.name for p in ROOT.glob("*.py") if p.name not in ("quicktools.py", "tool_manager.py")
                                  and read_metadata(p.stem, p.read_text(encoding="utf-8")).get("id") == tool_id), "")
        else:
            source = path if path.exists() else disabled
        new_id = sys.argv[3] if len(sys.argv) > 3 else ""
        if not new_id or not ID_RE.fullmatch(new_id) or new_id in load_builtin_ids() or (USER / (new_id + ".py")).exists():
            raise ValueError("معرّف النسخة الجديدة غير صالح أو مستخدم")
        if not source.is_file():
            raise ValueError("تعذر العثور على كود الأداة")
        old = read_metadata(tool_id, source.read_text(encoding="utf-8"))
        new_meta = dict(old)
        new_meta.update({"id": new_id, "name": (sys.argv[4] if len(sys.argv) > 4 else old.get("name", tool_id)) + " - نسخة"})
        save_source(new_id, source.read_text(encoding="utf-8"), new_meta)
        print(json.dumps({"ok": True, "message": "تم إنشاء نسخة مستقلة", "id": new_id}, ensure_ascii=False))

    elif action == "delete":
        if builtin:
            raise ValueError("الأدوات الأصلية لا تُحذف")
        for candidate in (path, disabled, metadata_path(tool_id)):
            if candidate.exists():
                backup(candidate, tool_id)
                candidate.unlink()
        print(json.dumps({"ok": True, "message": "تم حذف الإضافة مع حفظ نسخة احتياطية"}, ensure_ascii=False))

    elif action in ("disable", "enable"):
        if builtin:
            raise ValueError("لا يمكن تعطيل أداة أصلية من مدير الإضافات")
        if action == "disable":
            if not path.exists():
                raise ValueError("الإضافة غير موجودة أو معطلة")
            os.replace(path, disabled)
        else:
            if not disabled.exists():
                raise ValueError("لا توجد إضافة معطلة")
            validate_source(disabled.read_text(encoding="utf-8"))
            os.replace(disabled, path)
        print(json.dumps({"ok": True, "message": "تم تحديث حالة الإضافة"}, ensure_ascii=False))

    elif action == "restore":
        if builtin:
            raise ValueError("الأداة الأصلية لم تُستبدل")
        candidates = sorted(BACKUPS.glob(tool_id + "-*.py"), reverse=True)
        if not candidates:
            raise ValueError("لا توجد نسخة احتياطية لهذه الإضافة")
        source = candidates[0]
        validate_source(source.read_text(encoding="utf-8"))
        if path.exists():
            backup(path, tool_id)
        shutil.copy2(source, path)
        os.chmod(path, 0o600)
        metadata_candidates = sorted(BACKUPS.glob(tool_id + "-*.json"), reverse=True)
        if metadata_candidates:
            shutil.copy2(metadata_candidates[0], metadata_path(tool_id))
            os.chmod(metadata_path(tool_id), 0o600)
        if disabled.exists():
            disabled.unlink()
        print(json.dumps({"ok": True, "message": "تمت استعادة آخر نسخة احتياطية"}, ensure_ascii=False))

    elif action == "validate":
        code = sys.stdin.read()
        validate_source(code)
        print(json.dumps({"ok": True, "message": "صياغة Python سليمة؛ لا يلزم قالب محدد"}, ensure_ascii=False))

    else:
        raise ValueError("أمر الإدارة غير مدعوم")

if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        message = str(exc) if isinstance(exc, (ValueError, SyntaxError)) else "تعذر تنفيذ إدارة الإضافة"
        print(json.dumps({"ok": False, "message": message}, ensure_ascii=False))
        raise SystemExit(1)
