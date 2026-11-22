#!/usr/bin/env python3
"""Safe management for user-owned Quick Tools plugins."""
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

def validate(code, expected_id=None):
    if len(code.encode("utf-8")) > 256 * 1024:
        raise ValueError("حجم الأداة يتجاوز 256 كيلوبايت")
    tree = ast.parse(code, filename="<plugin>", mode="exec")
    values = {}
    for node in tree.body:
        if isinstance(node, ast.Assign):
            for target in node.targets:
                if isinstance(target, ast.Name) and target.id in ("TOOL_ID", "TOOL_NAME", "TOOL_DESCRIPTION"):
                    if isinstance(node.value, ast.Constant):
                        values[target.id] = node.value.value
    tool_id = values.get("TOOL_ID")
    if not isinstance(tool_id, str) or not ID_RE.fullmatch(tool_id):
        raise ValueError("يجب تعريف TOOL_ID صالح داخل الأداة")
    if expected_id and tool_id != expected_id:
        raise ValueError("معرّف الأداة داخل الكود لا يطابق اسم الملف")
    if not isinstance(values.get("TOOL_NAME"), str) or not values["TOOL_NAME"].strip():
        raise ValueError("يجب تعريف TOOL_NAME")
    if "run" not in {n.name for n in tree.body if isinstance(n, (ast.FunctionDef, ast.AsyncFunctionDef))}:
        raise ValueError("يجب أن تحتوي الأداة على دالة run(raw, options)")
    return tool_id

def backup(path, tool_id=None):
    if path.exists():
        BACKUPS.mkdir(parents=True, exist_ok=True, mode=0o700)
        stamp = time.strftime("%Y%m%d-%H%M%S")
        target = BACKUPS / ((tool_id or path.stem) + "-" + stamp + "-" + str(time.time_ns())[-6:] + ".py")
        shutil.copy2(path, target)
        os.chmod(target, 0o600)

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
    if action == "save":
        if builtin:
            raise ValueError("لا يمكن استبدال الأداة الأصلية؛ أضف نسخة باسم مختلف")
        code = sys.stdin.read()
        validate(code, tool_id)
        backup(path)
        if disabled.exists():
            backup(disabled, tool_id)
        fd, temporary = tempfile.mkstemp(prefix=".plugin-", suffix=".py", dir=str(USER))
        try:
            with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as stream:
                stream.write(code)
            os.chmod(temporary, 0o600)
            os.replace(temporary, path)
            if disabled.exists():
                disabled.unlink()
        finally:
            if os.path.exists(temporary):
                os.unlink(temporary)
        print(json.dumps({"ok": True, "message": "تم حفظ الأداة والتحقق من صياغتها"}, ensure_ascii=False))
    elif action == "delete":
        if builtin:
            raise ValueError("الأدوات الأصلية لا تُحذف")
        if path.exists():
            backup(path)
            path.unlink()
        if disabled.exists():
            backup(disabled, tool_id)
            disabled.unlink()
        print(json.dumps({"ok": True, "message": "تم حذف الإضافة"}, ensure_ascii=False))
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
            validate(disabled.read_text(encoding="utf-8"), tool_id)
            os.replace(disabled, path)
        print(json.dumps({"ok": True, "message": "تم تحديث حالة الإضافة"}, ensure_ascii=False))
    elif action == "restore":
        if builtin:
            raise ValueError("الأداة الأصلية لم تُستبدل؛ لا تحتاج إلى استعادة")
        candidates = sorted(BACKUPS.glob(tool_id + "-*.py"), reverse=True)
        if not candidates:
            raise ValueError("لا توجد نسخة احتياطية لهذه الإضافة")
        source = candidates[0]
        validate(source.read_text(encoding="utf-8"), tool_id)
        backup(path)
        shutil.copy2(source, path)
        os.chmod(path, 0o600)
        if disabled.exists():
            disabled.unlink()
        print(json.dumps({"ok": True, "message": "تمت استعادة آخر نسخة احتياطية"}, ensure_ascii=False))
    elif action == "validate":
        code = sys.stdin.read()
        tool_id = validate(code)
        if tool_id in load_builtin_ids():
            raise ValueError("معرّف الأداة مستخدم لأداة أصلية")
        print(json.dumps({"ok": True, "tool_id": tool_id}, ensure_ascii=False))
    else:
        raise ValueError("أمر الإدارة غير مدعوم")

if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        print(json.dumps({"ok": False, "message": str(exc) if isinstance(exc, (ValueError, SyntaxError)) else "تعذر تنفيذ إدارة الأداة"}, ensure_ascii=False))
        raise SystemExit(1)
