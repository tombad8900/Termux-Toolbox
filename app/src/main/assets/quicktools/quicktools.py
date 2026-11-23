#!/usr/bin/env python3
"""Quick Tools host: legacy function plugins and ordinary standalone Python scripts."""
import argparse
import ast
import base64
import contextlib
import importlib.util
import inspect
import io
import json
import os
import re
import subprocess
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parent
USER_PLUGINS = Path(os.environ.get("QUICKTOOLS_USER_DIR", str(ROOT.parent / "user")))
ID_PATTERN = re.compile(r"^[a-z][a-z0-9_]{1,39}$")
MAX_INPUT_BYTES = 32 * 1024 * 1024

def parse_tree(path):
    try:
        return ast.parse(path.read_text(encoding="utf-8"), filename=str(path))
    except Exception:
        return None

def assigned_strings(tree):
    values = {}
    if tree is None:
        return values
    for node in tree.body:
        if isinstance(node, ast.Assign) and isinstance(node.value, ast.Constant):
            for target in node.targets:
                if isinstance(target, ast.Name):
                    values[target.id] = node.value.value
    return values

def is_legacy(tree, values):
    # A run() function is an optional adapter entry point; TOOL_ID is not required.
    return any(isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)) and node.name == "run"
               for node in (tree.body if tree else []))

def metadata_for(path, tool_id, values, disabled=False):
    meta = {}
    sidecar = USER_PLUGINS / (tool_id + ".json")
    if sidecar.is_file():
        try:
            parsed = json.loads(sidecar.read_text(encoding="utf-8"))
            if isinstance(parsed, dict):
                meta = parsed
        except Exception:
            meta = {}
    tree = parse_tree(path) if path.is_file() else None
    doc = ast.get_docstring(tree) if tree else None
    declared = []
    if tree:
        for node in tree.body:
            if isinstance(node, ast.Assign) and any(isinstance(t, ast.Name) and t.id == "TOOL_SETTINGS" for t in node.targets):
                try:
                    value = ast.literal_eval(node.value)
                    if isinstance(value, list): declared = value
                except Exception: pass
    settings_schema = meta.get("settings", declared)
    if not isinstance(settings_schema, list): settings_schema = []
    name = meta.get("name") or values.get("TOOL_NAME") or (doc.splitlines()[0] if doc else tool_id.replace("_", " ").title())
    description = meta.get("description") or values.get("TOOL_DESCRIPTION") or (
        "\n".join(doc.splitlines()[1:]) if doc and len(doc.splitlines()) > 1 else "")
    return {
        "id": tool_id,
        "name": str(name)[:80],
        "description": str(description)[:300],
        "icon": str(meta.get("icon") or values.get("TOOL_ICON") or "🧩")[:8],
        "category": str(meta.get("category") or values.get("TOOL_CATEGORY") or "عام")[:40],
        "settings": settings_schema[:30],
        "disabled": disabled
    }

def discover_tools():
    found = {}
    for folder, source in ((ROOT, "builtin"), (USER_PLUGINS, "user")):
        if not folder.is_dir():
            continue
        for path in sorted(folder.glob("*.py")):
            if path.name in ("quicktools.py", "tool_manager.py") or path.name.startswith("_"):
                continue
            tree = parse_tree(path)
            values = assigned_strings(tree)
            if source == "builtin":
                tool_id = values.get("TOOL_ID")
            else:
                meta_path = folder / (path.stem + ".json")
                tool_id = path.stem
                if not meta_path.exists() and isinstance(values.get("TOOL_ID"), str):
                    tool_id = values["TOOL_ID"]
            if not isinstance(tool_id, str) or not ID_PATTERN.fullmatch(tool_id):
                continue
            legacy = is_legacy(tree, values)
            item = metadata_for(path, tool_id, values)
            item.update({
                "source": source, "filename": path.name,
                "legacy": legacy, "kind": "legacy" if legacy else "script"
            })
            if tool_id not in found or source == "builtin":
                found[tool_id] = item
        if source == "user":
            for path in sorted(folder.glob("*.py.disabled")):
                tool_id = path.name[:-len(".py.disabled")]
                if not ID_PATTERN.fullmatch(tool_id) or tool_id in found:
                    continue
                tree = parse_tree(path)
                values = assigned_strings(tree)
                item = metadata_for(path, tool_id, values, disabled=True)
                item.update({"source": "user", "filename": path.name, "legacy": is_legacy(tree, values),
                             "kind": "legacy" if is_legacy(tree, values) else "script"})
                found[tool_id] = item
    return found

def parse_payload(data):
    if len(data) > MAX_INPUT_BYTES:
        raise ValueError("حجم المدخلات يتجاوز 32 ميجابايت")
    text = data.decode("utf-8-sig", "strict")
    try:
        payload = json.loads(text)
    except Exception:
        return text, [], {}
    if not isinstance(payload, dict) or payload.get("__quicktools_payload__") != 1:
        return text, [], {}
    input_text = payload.get("text", "")
    if not isinstance(input_text, str):
        raise ValueError("صيغة النص المرسل غير صالحة")
    files = payload.get("files", [])
    if not isinstance(files, list) or len(files) > 20:
        raise ValueError("قائمة الملفات غير صالحة")
    total = 0
    decoded = []
    for item in files:
        if not isinstance(item, dict) or not isinstance(item.get("name"), str) or not isinstance(item.get("data"), str):
            raise ValueError("بيانات أحد الملفات غير صالحة")
        try:
            content = base64.b64decode(item["data"], validate=True)
        except Exception:
            raise ValueError("تعذر فك ترميز أحد الملفات")
        total += len(content)
        if total > MAX_INPUT_BYTES:
            raise ValueError("إجمالي حجم الملفات يتجاوز 32 ميجابايت")
        decoded.append((Path(item["name"]).name[:120] or "input.txt", content))
    settings = payload.get("settings", {})
    if not isinstance(settings, dict) or len(settings) > 50: raise ValueError("إعدادات الإضافة غير صالحة")
    return input_text, decoded, settings

def find_missing_module(error_text):
    match = re.search(r"""No module named ['"]([^'"]+)['"]""", error_text or "")
    return match.group(1) if match else None

def find_platform_dependency_blocker(error_text):
    """Recognize browser drivers that pip cannot provide on this Android runtime."""
    text = (error_text or "").lower().replace("\\\\", "/")
    if "playwright/driver/node" in text or ("playwright" in text and "driver/node" in text):
        return (
            "هذا السكربت يحتاج مشغل Playwright الداخلي (Node.js)، لكنه غير موجود في بيئة Termux الحالية. "
            "تثبيت مكتبة Playwright عبر pip لا يوفّر هذا المشغل على Android؛ "
            "يلزم استخدام متصفح/مشغل متوافق مع Android أو خدمة متصفح خارجية."
        )
    return None

def uses_argument_files(tree):
    if tree is None:
        return False
    reads_argv = any(
        isinstance(node, ast.Attribute) and node.attr == "argv" and
        isinstance(node.value, ast.Name) and node.value.id == "sys"
        for node in ast.walk(tree)
    ) or any(
        isinstance(node, ast.ImportFrom) and node.module == "sys"
        and any(alias.name == "argv" for alias in node.names)
        for node in ast.walk(tree)
    )
    imports_argparse = any(
        isinstance(node, ast.Import) and any(alias.name == "argparse" for alias in node.names)
        or isinstance(node, ast.ImportFrom) and node.module == "argparse"
        for node in ast.walk(tree)
    )
    return reads_argv or imports_argparse

def dotted_name(node):
    if isinstance(node, ast.Name):
        return node.id
    if isinstance(node, ast.Attribute):
        parent = dotted_name(node.value)
        return parent + "." + node.attr if parent else node.attr
    if isinstance(node, ast.Call):
        return dotted_name(node.func)
    return ""

def expects_path_input(tree):
    if tree is None:
        return False
    path_checks = {
        "os.path.exists", "os.path.isfile", "os.path.isdir",
        "os.path.getsize", "os.path.getmtime", "os.stat"
    }
    path_methods = {"exists", "is_file", "is_dir", "stat", "read_text", "read_bytes"}
    for node in ast.walk(tree):
        if isinstance(node, ast.Call) and dotted_name(node.func) in path_checks:
            return True
        if isinstance(node, ast.Call) and isinstance(node.func, ast.Attribute):
            target = node.func.value
            if node.func.attr in path_methods and isinstance(target, ast.Call):
                if dotted_name(target.func).endswith("Path"):
                    return True
        if (isinstance(node, ast.Call) and isinstance(node.func, ast.Name) and node.func.id == "open"
                and node.args and isinstance(node.args[0], ast.Name)
                and node.args[0].id in {"raw", "text", "path", "file", "file_path", "filepath", "input_path", "source", "filename"}):
            return True
    return False

def extract_external_url(text):
    match = re.search(r"https?://[^\s<>\"']+", text or "", re.IGNORECASE)
    if not match:
        return None
    return match.group(0).rstrip(".,;:!?)]}")

def adapt_script_source(source, input_text):
    """Adapt common standalone scripts without changing the saved plugin file."""
    external_url = extract_external_url(input_text)
    if not external_url:
        return source, [], ""
    try:
        tree = ast.parse(source)
    except SyntaxError:
        return source, [], ""
    url_name = re.compile(r"(^|_)(url|uri|link|page|watch|video|stream|source|target)(_|$)", re.I)
    replacements = []
    line_offsets = [0]
    for line in source.splitlines(keepends=True):
        line_offsets.append(line_offsets[-1] + len(line))
    for node in ast.walk(tree):
        targets = []
        value = None
        if isinstance(node, ast.Assign):
            targets, value = node.targets, node.value
        elif isinstance(node, ast.AnnAssign):
            targets, value = [node.target], node.value
        if not isinstance(value, ast.Constant) or not isinstance(value.value, str):
            continue
        if not re.match(r"^https?://", value.value, re.I):
            continue
        names = []
        for target in targets:
            if isinstance(target, ast.Name):
                names.append(target.id)
        if not any(
            url_name.search(name) and not re.search(r"(^|_)(base|api|endpoint|host|origin|referer)(_|$)", name, re.I)
            for name in names
        ):
            continue
        start_line = value.lineno - 1
        end_line = value.end_lineno - 1
        start_col = len(source.splitlines()[start_line].encode("utf-8")[:value.col_offset].decode("utf-8", "ignore"))
        end_col = len(source.splitlines()[end_line].encode("utf-8")[:value.end_col_offset].decode("utf-8", "ignore"))
        start = line_offsets[start_line] + start_col
        end = line_offsets[end_line] + end_col
        replacements.append((start, end, repr(external_url)))
    if not replacements:
        network_calls = []
        for node in ast.walk(tree):
            if not isinstance(node, ast.Call):
                continue
            function_name = dotted_name(node.func).lower()
            if not any(function_name.endswith(name) for name in (
                ".get", ".post", ".head", ".request", ".urlopen", ".urlretrieve",
                ".goto", ".open", "urlopen", "urlretrieve"
            )):
                continue
            first = node.args[0] if node.args else None
            if function_name.endswith(".request") and len(node.args) > 1:
                first = node.args[1]
            if not isinstance(first, ast.Constant) or not re.match(r"^https?://", str(first.value), re.I):
                first = next((item.value for item in node.keywords
                              if item.arg in ("url", "url_or_request") and isinstance(item.value, ast.Constant)), first)
            if isinstance(first, ast.Constant) and isinstance(first.value, str) and re.match(r"^https?://", first.value, re.I):
                network_calls.append(first)
        if len(network_calls) == 1:
            value = network_calls[0]
            start_line, end_line = value.lineno - 1, value.end_lineno - 1
            lines = source.splitlines()
            start_col = len(lines[start_line].encode("utf-8")[:value.col_offset].decode("utf-8", "ignore"))
            end_col = len(lines[end_line].encode("utf-8")[:value.end_col_offset].decode("utf-8", "ignore"))
            replacements.append((line_offsets[start_line] + start_col,
                                 line_offsets[end_line] + end_col, repr(external_url)))

    adapted = source
    for start, end, replacement in sorted(replacements, reverse=True):
        adapted = adapted[:start] + replacement + adapted[end:]

    argv = []
    for node in ast.walk(tree):
        if not isinstance(node, ast.Call) or not dotted_name(node.func).endswith("add_argument"):
            continue
        if not node.args or not isinstance(node.args[0], ast.Constant) or not isinstance(node.args[0].value, str):
            continue
        argument = node.args[0].value
        normalized = argument.lstrip("-").replace("-", "_")
        if url_name.search(normalized):
            argv = [argument, external_url] if argument.startswith("-") else [external_url]
            break
    if not argv:
        reads_argv_one = any(
            isinstance(node, ast.Subscript) and (
                (isinstance(node.value, ast.Attribute) and isinstance(node.value.value, ast.Name)
                 and node.value.value.id == "sys" and node.value.attr == "argv")
                or (isinstance(node.value, ast.Name) and node.value.id == "argv")
            ) and isinstance(node.slice, ast.Constant) and node.slice.value == 1
            for node in ast.walk(tree)
        )
        if reads_argv_one:
            argv = [external_url]
    details = []
    if replacements:
        details.append("تم استبدال رابط ثابت في نسخة التشغيل المؤقتة")
    if argv:
        details.append("تم تمرير الرابط كوسيط تشغيل")
    reads_input = any(
        isinstance(node, ast.Call) and isinstance(node.func, ast.Name) and node.func.id == "input"
        for node in ast.walk(tree)
    )
    reads_stdin = any(
        isinstance(node, ast.Attribute) and node.attr == "stdin" and
        isinstance(node.value, ast.Name) and node.value.id == "sys"
        for node in ast.walk(tree)
    )
    if reads_input or reads_stdin:
        details.append("تم تمرير الرابط إلى stdin/input()")
    elif not replacements and not argv:
        details.append("تم توفير الرابط عبر stdin وQUICKTOOLS_INPUT_URL؛ لم يُكتشف موضع إدخال صريح داخل الكود")
    return adapted, argv, "؛ ".join(details)

def load_legacy(path, source_override=None):
    name = "quicktool_user_" + path.stem
    if source_override is None:
        spec = importlib.util.spec_from_file_location(name, path)
        if spec is None or spec.loader is None:
            raise ValueError("تعذر تحميل الإضافة القديمة")
        module = importlib.util.module_from_spec(spec)
        spec.loader.exec_module(module)
    else:
        import types
        module = types.ModuleType(name)
        module.__file__ = str(path)
        sys.path.insert(0, str(path.parent))
        try:
            exec(compile(source_override, str(path), "exec"), module.__dict__)
        finally:
            try: sys.path.remove(str(path.parent))
            except ValueError: pass
    if not callable(getattr(module, "run", None)):
        raise ValueError("دالة تشغيل الإضافة القديمة غير موجودة")
    return module

def execute_tool(tool, args, raw_bytes):
    started = time.monotonic()
    input_text, files, settings = parse_payload(raw_bytes)
    file_texts = []
    with tempfile.TemporaryDirectory(prefix="termux-toolbox-quicktool-") as temp_dir:
        temp_paths = []
        for index, (name, content) in enumerate(files, start=1):
            safe_name = re.sub(r"[^A-Za-z0-9_.\-\u0600-\u06ff]", "_", name).strip("._") or "input.txt"
            path = Path(temp_dir) / (f"{index:02d}_{safe_name}")
            path.write_bytes(content)
            temp_paths.append(str(path))
            file_texts.append(content.decode("utf-8-sig", "strict"))
        combined = input_text
        if file_texts:
            joined = "\n".join(file_texts)
            combined = (combined + "\n" + joined).strip() if combined.strip() else joined

        path = (ROOT if tool["source"] == "builtin" else USER_PLUGINS) / tool["filename"]
        deps_dir = ROOT.parent.parent / "deps" / tool["id"]
        if deps_dir.is_dir():
            sys.path.insert(0, str(deps_dir))
        tree = parse_tree(path)
        if tree is None:
            raise ValueError("تعذر قراءة صياغة كود الأداة")
        original_source = path.read_text(encoding="utf-8")
        adapted_source, adapted_argv, adaptation_note = adapt_script_source(original_source, combined)
        if tool["legacy"]:
            module = load_legacy(path, adapted_source)
            options = {"settings": settings, "input_files": temp_paths,
                       "input_file_names": [name for name, _ in files]}
            path_mode = bool(files) and expects_path_input(tree)
            run_inputs = temp_paths if path_mode else [combined]
            run_names = [name for name, _ in files] if path_mode else []
            captured_out, captured_err = io.StringIO(), io.StringIO()
            per_file_outputs = []
            per_file_summaries = []
            per_file_ok = []
            signature = inspect.signature(module.run)
            parameters = list(signature.parameters.values())
            positional = [item for item in parameters if item.kind in (
                inspect.Parameter.POSITIONAL_ONLY, inspect.Parameter.POSITIONAL_OR_KEYWORD
            )]
            has_varargs = any(item.kind == inspect.Parameter.VAR_POSITIONAL for item in parameters)
            previous_stdin = sys.stdin
            try:
                with contextlib.redirect_stdout(captured_out), contextlib.redirect_stderr(captured_err):
                    for index, current_input in enumerate(run_inputs):
                        sys.stdin = io.StringIO(current_input)
                        if has_varargs or len(positional) >= 2:
                            result = module.run(current_input, options)
                        elif len(positional) == 1:
                            result = module.run(current_input)
                        else:
                            result = module.run()
                        if isinstance(result, dict) and "output" in result:
                            file_output = str(result.get("output", ""))
                            file_summary = str(result.get("summary", "اكتملت الأداة"))
                            file_ok = bool(result.get("ok", True))
                        elif result is None:
                            file_output, file_summary, file_ok = "", "اكتمل تشغيل الإضافة", True
                        else:
                            file_output, file_summary, file_ok = str(result), "اكتمل تشغيل الإضافة", True
                        if path_mode and len(run_inputs) > 1:
                            heading = run_names[index] if index < len(run_names) else f"ملف {index + 1}"
                            per_file_outputs.append("===== " + heading + " =====\n" + file_output)
                        else:
                            per_file_outputs.append(file_output)
                        per_file_summaries.append(file_summary)
                        per_file_ok.append(file_ok)
            finally:
                sys.stdin = previous_stdin
            printed = captured_out.getvalue()
            errors = captured_err.getvalue()
            output_parts = ([printed] if printed else []) + [part for part in per_file_outputs if part]
            output = "\n".join(output_parts)
            if errors:
                output = (output + "\n" + errors).strip()
            summary = "\n".join(part for part in per_file_summaries if part)
            ok = all(per_file_ok)
            response = {"ok": ok, "summary": summary or "اكتمل تشغيل الإضافة", "output": output,
                        "elapsed_ms": int((time.monotonic() - started) * 1000)}
            if adaptation_note:
                response["adaptation"] = adaptation_note
            return response

        argv_files = temp_paths if files and uses_argument_files(tree) else []
        try:
            wrapper_path = Path(temp_dir) / "quicktools-adapted-entry.py"
            wrapper = (
                "import sys; from pathlib import Path; "
                "source = " + repr(adapted_source) + "; "
                "original = " + repr(str(path)) + "; "
                "injected_args = " + repr(adapted_argv + argv_files) + "; "
                "sys.path.insert(0, str(Path(original).parent)); "
                "sys.argv = [original] + injected_args; "
                "ns = {'__name__': '__main__', '__file__': original}; "
                "exec(compile(source, original, 'exec'), ns)"
            )
            wrapper_path.write_text(wrapper, encoding="utf-8")
            child = subprocess.run(
                [sys.executable, str(wrapper_path)],
                input=combined.encode("utf-8"),
                stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                timeout=600, cwd=str(Path.home()),
                env=dict(os.environ, TERMUX_TOOLBOX_SETTINGS=json.dumps(settings, ensure_ascii=False),
                         QUICKTOOLS_INPUT_URL=extract_external_url(combined) or "",
                         PYTHONPATH=str(deps_dir) + os.pathsep + os.environ.get("PYTHONPATH", ""))
            )
            stdout = child.stdout.decode("utf-8", "replace")
            stderr = child.stderr.decode("utf-8", "replace")
            output = stdout
            if stderr:
                output = (output + ("\n" if output else "") + stderr).strip()
            summary = "اكتمل تشغيل السكربت" if child.returncode == 0 else f"انتهى السكربت برمز خطأ {child.returncode}"
            response = {"ok": child.returncode == 0, "summary": summary, "output": output,
                        "elapsed_ms": int((time.monotonic() - started) * 1000)}
            missing = find_missing_module(stderr)
            if missing:
                response["missing_module"] = missing
                response["summary"] = "مكتبة Python غير مثبتة: " + missing
            blocker = find_platform_dependency_blocker(stderr)
            if blocker:
                response["ok"] = False
                response["compatibility_blocker"] = "playwright_driver_node"
                response["summary"] = blocker
            if adaptation_note:
                response["adaptation"] = adaptation_note
            return response
        except subprocess.TimeoutExpired:
            return {"ok": False, "summary": "انتهت مهلة تشغيل السكربت", "output": "",
                    "elapsed_ms": int((time.monotonic() - started) * 1000)}

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--tool", default="list_cleaner")
    parser.add_argument("--list-tools", action="store_true")
    # Plugin settings travel through the authenticated stdin payload.
    args = parser.parse_args()
    tools = discover_tools()
    if args.list_tools:
        print(json.dumps(list(sorted(tools.values(), key=lambda item: (item["source"] != "builtin", item["name"].casefold()))),
                         ensure_ascii=False))
        return 0
    try:
        tool = tools.get(args.tool)
        if tool is None or tool.get("disabled"):
            raise ValueError("الأداة غير موجودة أو معطلة")
        response = execute_tool(tool, args, sys.stdin.buffer.read())
        print(json.dumps(response, ensure_ascii=False))
        return 0
    except UnicodeDecodeError:
        response = {"ok": False, "summary": "ترميز المدخلات غير مدعوم؛ استخدم ملف UTF-8 أو UTF-16.", "output": ""}
    except Exception as exc:
        missing = exc.name if isinstance(exc, ModuleNotFoundError) else find_missing_module(str(exc))
        if missing:
            response = {
                "ok": False,
                "summary": "مكتبة Python غير مثبتة: " + str(missing),
                "output": "تعذر استيراد المكتبة: " + str(missing),
                "missing_module": str(missing)
            }
        else:
            message = str(exc) if isinstance(exc, (ValueError, SyntaxError)) else "تعذر تنفيذ الأداة"
            response = {"ok": False, "summary": message[:300], "output": ""}
    print(json.dumps(response, ensure_ascii=False))
    return 0

if __name__ == "__main__":
    raise SystemExit(main())
