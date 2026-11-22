#!/usr/bin/env python3
"""Minimal plugin host for Termux Toolbox Quick Tools."""
import argparse
import ast
import importlib.util
import json
import os
import re
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent
USER_PLUGINS = Path(os.environ.get("QUICKTOOLS_USER_DIR", str(ROOT.parent / "user")))
ID_PATTERN = re.compile(r"^[a-z][a-z0-9_]{1,39}$")

def load_plugins():
    found = {}
    for folder in (ROOT, USER_PLUGINS):
        if not folder.is_dir():
            continue
        for path in sorted(folder.glob("*.py")):
            if path.name == Path(__file__).name or path.name.startswith("_"):
                continue
            try:
                spec = importlib.util.spec_from_file_location("quicktool_" + path.stem, path)
                if spec is None or spec.loader is None:
                    continue
                module = importlib.util.module_from_spec(spec)
                spec.loader.exec_module(module)
                tool_id = str(getattr(module, "TOOL_ID", ""))
                if not ID_PATTERN.fullmatch(tool_id) or not callable(getattr(module, "run", None)):
                    continue
                # Built-ins take precedence; user plugins may only add new IDs.
                if tool_id not in found or folder == ROOT:
                    found[tool_id] = module
            except Exception:
                # A broken plugin must not prevent other tools from loading.
                continue
    return found

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--tool", default="list_cleaner")
    parser.add_argument("--list-tools", action="store_true")
    parser.add_argument("--timeout", type=int, default=8)
    parser.add_argument("--threads", type=int, default=20)
    parser.add_argument("--mode", choices=("sample", "full"), default="sample")
    parser.add_argument("--sample-size", type=int, default=50)
    parser.add_argument("--target", choices=("m3u", "json", "csv", "txt"), default="m3u")
    args = parser.parse_args()
    plugins = load_plugins()
    if args.list_tools:
        items = [{
            "id": key,
            "name": str(getattr(module, "TOOL_NAME", key)),
            "description": str(getattr(module, "TOOL_DESCRIPTION", "")),
            "source": "builtin" if Path(module.__file__).parent == ROOT else "user",
            "filename": Path(module.__file__).name,
            "disabled": False
        } for key, module in sorted(plugins.items())]
        for disabled_path in sorted(USER_PLUGINS.glob("*.py.disabled")):
            try:
                tree = ast.parse(disabled_path.read_text(encoding="utf-8"))
                values = {}
                for node in tree.body:
                    if isinstance(node, ast.Assign) and isinstance(node.value, ast.Constant):
                        for target in node.targets:
                            if isinstance(target, ast.Name) and target.id in ("TOOL_ID", "TOOL_NAME", "TOOL_DESCRIPTION"):
                                values[target.id] = node.value.value
                disabled_id = values.get("TOOL_ID")
                if (isinstance(disabled_id, str) and ID_PATTERN.fullmatch(disabled_id)
                        and disabled_id not in plugins):
                    items.append({
                        "id": disabled_id,
                        "name": str(values.get("TOOL_NAME", disabled_id)),
                        "description": str(values.get("TOOL_DESCRIPTION", "")),
                        "source": "user",
                        "filename": disabled_path.name,
                        "disabled": True
                    })
            except Exception:
                continue
        print(json.dumps(items, ensure_ascii=False))
        return 0
    started = time.monotonic()
    try:
        module = plugins.get(args.tool)
        if module is None:
            raise ValueError("الأداة غير موجودة")
        raw = sys.stdin.read()
        result = module.run(raw, vars(args))
        if not isinstance(result, dict) or "output" not in result:
            raise ValueError("صيغة نتيجة الأداة غير صحيحة")
        response = {
            "ok": bool(result.get("ok", True)),
            "summary": str(result.get("summary", "اكتملت الأداة")),
            "output": str(result["output"]),
            "elapsed_ms": int((time.monotonic() - started) * 1000)
        }
        print(json.dumps(response, ensure_ascii=False))
        return 0  # Tool failures are returned as JSON; keep the transport pipeline successful.
    except Exception as exc:
        message = str(exc) if isinstance(exc, ValueError) else "تعذر تنفيذ الأداة"
        print(json.dumps({"ok": False, "summary": message, "output": ""}, ensure_ascii=False))
        return 0

if __name__ == "__main__":
    raise SystemExit(main())
