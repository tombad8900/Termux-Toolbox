#!/usr/bin/env python3
"""Offline regression checks for the isolated Quick Tools plugin host."""
import hashlib
import importlib.util
import json
import subprocess
import sys
import os
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets/quicktools"
RUNNER = ASSETS / "quicktools.py"
EXPECTED = {"quicktools.py", "iptv_checker.py", "link_checker.py", "format_converter.py", "list_cleaner.py", "tool_manager.py"}

def run(args, text="", env=None):
    result = subprocess.run(
        [sys.executable, str(RUNNER), *args],
        input=text, text=True, capture_output=True, check=True, env=env
    )
    return json.loads(result.stdout)

def run_with_settings(tool, text, settings, env=None):
    payload = json.dumps({"__quicktools_payload__": 1, "text": text, "files": [], "settings": settings}, ensure_ascii=False)
    return run(["--tool", tool], payload, env=env)

def load_plugin(filename):
    spec = importlib.util.spec_from_file_location("test_" + filename[:-3], ASSETS / filename)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module

def main():
    manifest = json.loads((ASSETS / "manifest.json").read_text(encoding="utf-8"))
    assert manifest["version"] == 7
    assert set(manifest["files"]) == EXPECTED - {"manifest.json"}
    archive_source = (ROOT / "app/src/main/java/com/tombad8900/termuxtoolbox/QuickToolsBundleArchive.kt").read_text(encoding="utf-8")
    installer_source = (ROOT / "app/src/main/java/com/tombad8900/termuxtoolbox/QuickToolsInstaller.kt").read_text(encoding="utf-8")
    socket_source = (ROOT / "app/src/main/java/com/tombad8900/termuxtoolbox/QuickToolsSocketTransfer.kt").read_text(encoding="utf-8")
    activity_source = (ROOT / "app/src/main/java/com/tombad8900/termuxtoolbox/QuickToolsActivity.kt").read_text(encoding="utf-8")
    manifest_source = (ROOT / "app/src/main/AndroidManifest.xml").read_text(encoding="utf-8")
    assert "quicktools/tool_manager.py" in archive_source
    assert 'manifest.get("version") != 7' in installer_source
    assert "QuickToolsSocketTransfer" in installer_source and "QuickToolsSocketTransfer" in activity_source
    assert '"127.0.0.1"' in socket_source and "MessageDigest.isEqual" in socket_source
    assert "content read" not in activity_source and "content write" not in activity_source
    assert "QuickToolsBundleProvider" not in manifest_source
    assert "INSTALL_VERSION = 7" in activity_source
    assert 'getInt("installed_version", 0)' in activity_source
    assert "ACTION_OPEN_DOCUMENT" in activity_source
    assert "offerMissingModule" in activity_source and '"-m", "pip", "install"' in activity_source
    assert '"--target"' in activity_source and "quick-tools/deps" in activity_source
    assert "copyResult(lastOutput" in activity_source
    assert "setOnLongClickListener" in activity_source
    runner_source = (ASSETS / "quicktools.py").read_text(encoding="utf-8")
    assert "TOOL_ID is not required" in runner_source
    assert "adapt_script_source" in runner_source
    assert "QUICKTOOLS_INPUT_URL" in runner_source
    assert "wrapper_path.write_text" in runner_source
    assert runner_module.find_platform_dependency_blocker(
        "FileNotFoundError: /data/data/com.termux/files/usr/lib/python3.14/site-packages/playwright/driver/node"
    )
    assert runner_module.find_platform_dependency_blocker("ordinary missing file") is None
    runner_spec = importlib.util.spec_from_file_location("quicktools_adapter_test", RUNNER)
    runner_module = importlib.util.module_from_spec(runner_spec)
    runner_spec.loader.exec_module(runner_module)
    static_code = 'page_url = "https://old.example/watch"\nprint(page_url)\n'
    adapted_code, adapted_args, adaptation_note = runner_module.adapt_script_source(
        static_code, "https://new.example/watch/123"
    )
    assert "https://new.example/watch/123" in adapted_code
    assert adapted_args == [] and adaptation_note
    stdin_code = "value = input()\nprint(value)\n"
    _, stdin_args, stdin_note = runner_module.adapt_script_source(
        stdin_code, "https://new.example/watch/stdin"
    )
    assert stdin_args == [] and "stdin/input()" in stdin_note
    argparse_code = (
        "import argparse\nparser = argparse.ArgumentParser()\n"
        "parser.add_argument('--page-url', required=True)\n"
        "args = parser.parse_args()\nprint(args.page_url)\n"
    )
    unchanged, url_args, argparse_note = runner_module.adapt_script_source(
        argparse_code, "https://new.example/watch/456"
    )
    assert unchanged == argparse_code
    assert url_args == ["--page-url", "https://new.example/watch/456"] and argparse_note
    direct_code = 'class Client:\n    def get(self, url):\n        print(url)\nclient = Client()\nclient.get("https://old.example/api")\n'
    direct_adapted, direct_args, direct_note = runner_module.adapt_script_source(
        direct_code, "https://new.example/watch/direct"
    )
    assert "https://new.example/watch/direct" in direct_adapted
    assert direct_args == [] and direct_note
    base_code = 'base_url = "https://api.example/v1"\n'
    base_adapted, _, _ = runner_module.adapt_script_source(base_code, "https://new.example/watch")
    assert base_adapted == base_code
    assert "expects_path_input" in runner_source and "path_mode" in runner_source
    for name, digest in manifest["files"].items():
        assert hashlib.sha256((ASSETS / name).read_bytes()).hexdigest() == digest, name

    tools = run(["--list-tools"])
    builtin_by_id = {item["id"]: item for item in tools}
    assert len(builtin_by_id["iptv_checker"]["settings"]) == 4
    assert len(builtin_by_id["link_checker"]["settings"]) == 4
    assert builtin_by_id["format_converter"]["settings"][0]["key"] == "target"
    assert builtin_by_id["list_cleaner"]["settings"] == []
    assert "--mode" not in activity_source and "--sample-size" not in activity_source
    assert {item["id"] for item in tools} == {
        "iptv_checker", "link_checker", "format_converter", "list_cleaner"
    }

    large = "\n".join(f"item-{index % 100}" for index in range(100_000))
    cleaned = run(["--tool", "list_cleaner"], large)
    assert cleaned["ok"] and len(cleaned["output"].splitlines()) == 100

    m3u = (
        '#EXTM3U url-tvg="https://guide.test/epg.xml"\n'
        '#EXTVLCOPT:http-user-agent=Example\n'
        '#EXTINF:-1 tvg-id="ar1" tvg-name="قناة عربية" tvg-logo="https://img.test/a.png" group-title="Egypt",قناة عربية\n'
        '#KODIPROP:inputstream.adaptive.manifest_type=hls\n'
        'https://example.test/live/one\n'
    )
    converted = run_with_settings("format_converter", m3u, {"target": "json"})
    parsed = json.loads(converted["output"])
    records = parsed["channels"]
    assert records[0]["name"] == "قناة عربية"
    assert records[0]["url"] == "https://example.test/live/one"
    assert records[0]["attributes"]["group-title"] == "Egypt"
    assert records[0]["attributes"]["tvg-id"] == "ar1"
    assert records[0]["directives"] == [
        "#EXTVLCOPT:http-user-agent=Example",
        "#KODIPROP:inputstream.adaptive.manifest_type=hls",
    ]
    restored = run_with_settings("format_converter", converted["output"], {"target": "m3u"})
    for preserved in ('#EXTM3U url-tvg=', '#EXTVLCOPT:', '#EXTINF:-1 tvg-id="ar1"',
                      'group-title="Egypt",قناة عربية', '#KODIPROP:', 'https://example.test/live/one'):
        assert preserved in restored["output"], preserved

    csv_output = run_with_settings("format_converter", converted["output"], {"target": "csv"})
    csv_to_m3u = run_with_settings("format_converter", csv_output["output"], {"target": "m3u"})
    assert 'group-title="Egypt"' in csv_to_m3u["output"]
    assert "قناة عربية" in csv_to_m3u["output"]

    json_channels = json.dumps([{"name": "قناة اختبار", "url": "https://example.test/a",
                                 "group": "News", "tvg-id": "news1"}], ensure_ascii=False)
    json_to_m3u = run_with_settings("format_converter", json_channels, {"target": "m3u"})
    assert 'group-title="News"' in json_to_m3u["output"] and 'tvg-id="news1"' in json_to_m3u["output"]

    invalid_m3u = run_with_settings("format_converter", '[{"name":"missing url"}]', {"target": "m3u"})
    assert not invalid_m3u["ok"] and "لا تحتوي رابطًا" in invalid_m3u["summary"]
    injection_input = json.dumps([{"name": "safe\n#EXTINF:-1,Injected",
                                    "url": "https://example.test/a"}], ensure_ascii=False)
    injection = run_with_settings("format_converter", injection_input, {"target": "m3u"})
    assert sum(line.startswith("#EXTINF:") for line in injection["output"].splitlines()) == 1

    iptv = load_plugin("iptv_checker.py")
    secret_url = "https://example.test/live/alice/secret/123.m3u8?username=alice&password=secret&token=abc"
    masked = iptv.mask_url(secret_url)
    assert all(secret not in masked for secret in ("alice", "secret", "abc"))
    assert "[مسار مخفي]" in masked

    links = load_plugin("link_checker.py")
    link_masked = links.mask_url("https://alice:secret@example.test/live/alice/secret?token=abc")
    assert all(secret not in link_masked for secret in ("alice", "secret", "abc"))

    invalid_links = run(["--tool", "link_checker"], "no links here")
    assert not invalid_links["ok"]
    assert "لم أجد روابط" in invalid_links["summary"]

    manager = ASSETS / "tool_manager.py"
    valid_plugin = """TOOL_ID = "manual_sample"
TOOL_NAME = "Manual Sample"
TOOL_DESCRIPTION = "test plugin"
def run(raw, options):
    return {"output": raw, "summary": "ok"}
"""
    with tempfile.TemporaryDirectory() as user_dir:
        env = dict(os.environ, QUICKTOOLS_USER_DIR=user_dir)
        def manage(action, tool_id, code=""):
            return subprocess.run([sys.executable, str(manager), action, tool_id],
                                  input=code, text=True, capture_output=True, env=env)
        saved = manage("save", "manual_sample", valid_plugin)
        assert saved.returncode == 0 and json.loads(saved.stdout)["ok"]
        path = Path(user_dir) / "manual_sample.py"
        assert path.read_text(encoding="utf-8") == valid_plugin

        # Plugin-specific settings are delivered to legacy run(raw, options) without shared defaults.\n        configured = """def run(raw, options):\n    return {\"output\": str(options.get(\"settings\", {}).get(\"limit\")), \"summary\": \"settings\"}\n"""\n        assert manage("save", "configured_tool", configured).returncode == 0\n        configured_meta = json.dumps([{"key":"limit","label":"Maximum items","type":"number","default":7,"min":1,"max":99}])\n        configured_set = subprocess.run([sys.executable, str(manager), "metadata", "configured_tool", "Configured", "", "🧩", "عام", configured_meta], text=True, capture_output=True, env=env)\n        assert configured_set.returncode == 0 and json.loads(configured_set.stdout)["ok"]\n        configured_result = run(["--tool", "configured_tool"], json.dumps({"__quicktools_payload__":1,"text":"","files":[],"settings":{"limit":13}}), env=env)\n        assert configured_result["ok"] and configured_result["output"] == "13"\n\n        # Ordinary scripts require no TOOL_ID, TOOL_NAME, or run() wrapper.
        plain_script = r"""import re
from collections import Counter

text = input("الصق النص: ")
words = re.findall(r"\S+", text)
print("عدد الكلمات:", len(words))
print(Counter(w.casefold() for w in words).most_common(10))
"""
        raw_saved = manage("save", "raw_counter", plain_script)
        assert raw_saved.returncode == 0 and json.loads(raw_saved.stdout)["ok"]
        assert (Path(user_dir) / "raw_counter.py").read_text(encoding="utf-8") == plain_script
        raw_result = run(["--tool", "raw_counter"], "one two one three\n", env=env)
        assert raw_result["ok"] and "عدد الكلمات: 4" in raw_result["output"]
        assert "('one', 2)" in raw_result["output"]

        hardcoded_url_script = 'page_url = "https://old.example/watch"\nprint(page_url)\n'
        assert manage("save", "hardcoded_url", hardcoded_url_script).returncode == 0
        injected_url = run(["--tool", "hardcoded_url"], "https://new.example/watch/789", env=env)
        assert injected_url["ok"] and "https://new.example/watch/789" in injected_url["output"]
        assert "https://old.example/watch" not in injected_url["output"]

        argparse_url_script = (
            "import argparse\nparser = argparse.ArgumentParser()\n"
            "parser.add_argument('--page-url', required=True)\n"
            "args = parser.parse_args()\nprint(args.page_url)\n"
        )
        assert manage("save", "argparse_url", argparse_url_script).returncode == 0
        argparse_url = run(["--tool", "argparse_url"], "https://new.example/watch/999", env=env)
        assert argparse_url["ok"] and "https://new.example/watch/999" in argparse_url["output"]
        
        direct_url_script = 'class Client:\n    def get(self, url):\n        print(url)\nclient = Client()\nclient.get("https://old.example/api")\n'
        assert manage("save", "direct_url", direct_url_script).returncode == 0
        direct_url = run(["--tool", "direct_url"], "https://new.example/watch/direct", env=env)
        assert direct_url["ok"] and "https://new.example/watch/direct" in direct_url["output"]

        file_large_text = "\n".join(f"file-item-{index % 100}" for index in range(100_000))
        file_large_payload = json.dumps({
            "__quicktools_payload__": 1,
            "text": "",
            "files": [{
                "name": "large-list.txt",
                "data": __import__("base64").b64encode(file_large_text.encode("utf-8")).decode("ascii")
            }]
        }, ensure_ascii=False)
        file_large_result = run(["--tool", "list_cleaner"], file_large_payload, env=env)
        assert file_large_result["ok"] and len(file_large_result["output"].splitlines()) == 100

        missing_script = """import quicktools_missing_dependency_for_test_12345
"""
        assert manage("save", "missing_dependency", missing_script).returncode == 0
        missing_result = run(["--tool", "missing_dependency"], "", env=env)
        assert not missing_result["ok"]
        assert missing_result["missing_module"] == "quicktools_missing_dependency_for_test_12345"

        # Optional run() functions are adapted even without any TOOL_ID metadata.
        one_arg_script = """def run(text):
    return text.upper()
"""
        assert manage("save", "one_arg_tool", one_arg_script).returncode == 0
        one_arg_result = run(["--tool", "one_arg_tool"], "hello", env=env)
        assert one_arg_result["ok"] and "HELLO" in one_arg_result["output"]

        # File-oriented ordinary scripts receive temporary paths in argv; the temp file is removed afterwards.
        file_script = """import sys
from pathlib import Path
source = Path(sys.argv[1])
print(source)
print(source.read_text(encoding="utf-8"))
"""
        assert manage("save", "path_reader", file_script).returncode == 0
        file_payload = json.dumps({
            "__quicktools_payload__": 1,
            "text": "",
            "files": [{"name": "sample.txt", "data": __import__("base64").b64encode("ملف تجريبي".encode("utf-8")).decode("ascii")}]
        }, ensure_ascii=False)
        file_result = run(["--tool", "path_reader"], file_payload, env=env)
        assert file_result["ok"] and "ملف تجريبي" in file_result["output"]
        temporary_path = Path(file_result["output"].splitlines()[0])
        assert not temporary_path.exists()

        # Legacy run() tools that inspect filesystem paths receive temporary file paths.
        legacy_path_script = """import os
def run(raw, options):
    return {"ok": os.path.exists(raw), "summary": "path", "output": raw}
"""
        assert manage("save", "legacy_path_tool", legacy_path_script).returncode == 0
        legacy_path_result = run(["--tool", "legacy_path_tool"], file_payload, env=env)
        assert legacy_path_result["ok"] and Path(legacy_path_result["output"]).is_absolute()
        assert not Path(legacy_path_result["output"]).exists()

        multiple_payload = json.dumps({
            "__quicktools_payload__": 1,
            "text": "",
            "files": [
                {"name": "first.txt", "data": __import__("base64").b64encode(b"first").decode("ascii")},
                {"name": "second.txt", "data": __import__("base64").b64encode(b"second").decode("ascii")}
            ]
        })
        multiple_path_result = run(["--tool", "legacy_path_tool"], multiple_payload, env=env)
        reported_paths = [line for line in multiple_path_result["output"].splitlines() if line.startswith("/")]
        assert multiple_path_result["ok"] and len(reported_paths) == 2
        assert all(not Path(item).exists() for item in reported_paths)

        assert (Path(user_dir) / "raw_counter.json").is_file()
        assert path.exists()
        revised = valid_plugin.replace("Manual Sample", "Manual Sample V2")
        replaced = manage("save", "manual_sample", revised)
        assert replaced.returncode == 0
        backups = list((Path(user_dir) / ".backups").glob("manual_sample-*.py"))
        assert len(backups) == 1
        restored = manage("restore", "manual_sample")
        assert restored.returncode == 0
        assert "Manual Sample" in path.read_text(encoding="utf-8")
        disabled = manage("disable", "manual_sample")
        assert disabled.returncode == 0 and not path.exists()
        listed_disabled = run(["--list-tools"], env=env)
        entry = next(item for item in listed_disabled if item["id"] == "manual_sample")
        assert entry["disabled"] and entry["filename"].endswith(".py.disabled")
        enabled = manage("enable", "manual_sample")
        assert enabled.returncode == 0 and path.exists()
        disabled_again = manage("disable", "manual_sample")
        assert disabled_again.returncode == 0
        deleted_disabled = manage("delete", "manual_sample")
        assert deleted_disabled.returncode == 0 and not path.exists()
        restored_deleted = manage("restore", "manual_sample")
        assert restored_deleted.returncode == 0 and path.exists()
        deleted = manage("delete", "manual_sample")
        assert deleted.returncode == 0 and not path.exists()
        invalid = manage("save", "manual_sample", "def broken(:\n")
        assert invalid.returncode != 0 and not path.exists()
        protected = manage("delete", "iptv_checker")
        assert protected.returncode != 0

    print("QUICKTOOLS_MANIFEST_HASHES_OK")
    print("QUICKTOOLS_PLUGIN_REGISTRY_OK")
    print("QUICKTOOLS_LIST_CLEANER_100K_OK")
    print("QUICKTOOLS_M3U_METADATA_ROUNDTRIP_OK")
    print("QUICKTOOLS_JSON_CSV_TO_M3U_OK")
    print("QUICKTOOLS_M3U_VALIDATION_OK")
    print("QUICKTOOLS_IPTV_CREDENTIAL_MASKING_OK")
    print("QUICKTOOLS_LINK_CHECKER_INPUT_VALIDATION_OK")
    print("QUICKTOOLS_RAW_SCRIPT_ADAPTER_OK")
    print("QUICKTOOLS_FILE_100K_INPUT_OK")
    print("QUICKTOOLS_RUN_FUNCTION_WITHOUT_TEMPLATE_OK")
    print("QUICKTOOLS_FILE_ARGUMENT_AND_TEMP_CLEANUP_OK")
    print("QUICKTOOLS_LEGACY_PATH_ADAPTER_OK")
    print("QUICKTOOLS_MISSING_MODULE_DETECTION_OK")

if __name__ == "__main__":
    main()
