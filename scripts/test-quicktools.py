#!/usr/bin/env python3
import importlib.util
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
RUNNER = ROOT / "app/src/main/assets/quicktools/quicktools.py"

def run(args, text=""):
    result = subprocess.run([sys.executable, str(RUNNER), *args], input=text, text=True, capture_output=True, check=True)
    return json.loads(result.stdout)

def main():
    tools = run(["--list-tools"])
    assert {x["id"] for x in tools} == {"iptv_checker", "link_checker", "format_converter", "list_cleaner"}

    large = "\n".join(f"item-{i % 100}" for i in range(100_000))
    cleaned = run(["--tool", "list_cleaner"], large)
    assert cleaned["ok"] and "100 عنصرًا فريدًا" in cleaned["summary"]
    assert len(cleaned["output"].splitlines()) == 100

    m3u = "#EXTM3U\n#EXTINF:-1,Channel One\nhttps://example.test/live/1\n"
    converted = run(["--tool", "format_converter", "--target", "json"], m3u)
    data = json.loads(converted["output"])
    assert data[0]["name"] == "Channel One"

    spec = importlib.util.spec_from_file_location("quicktools_test_module", RUNNER)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    masked = module.mask_url("https://name:secret@example.test/live?username=alice&password=secret&token=abc")
    assert "secret" not in masked and "alice" not in masked and "abc" not in masked
    assert "***" in masked

    print("QUICKTOOLS_LIST_OK")
    print("QUICKTOOLS_LIST_CLEANER_100K_OK")
    print("QUICKTOOLS_M3U_JSON_CONVERSION_OK")
    print("QUICKTOOLS_IPTV_CREDENTIAL_MASKING_OK")

if __name__ == "__main__":
    main()
