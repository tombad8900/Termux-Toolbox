#!/usr/bin/env python3
"""Static regression test for protocol-version checks in the embedded bridge client."""
import ast
import re
import textwrap
from pathlib import Path

client_path=Path("app/src/main/java/com/tombad8900/termuxtoolbox/TermuxLocalBridgeClient.kt")
source=client_path.read_text(encoding="utf-8")
pattern=r'val BOOTSTRAP_SCRIPT = """\n(.*?)\n\s*"""\.trimIndent\(\)'
match=re.search(pattern,source,re.DOTALL)
assert match, "BOOTSTRAP_SCRIPT block not found"
bootstrap=textwrap.dedent(match.group(1))
tree=ast.parse(bootstrap,filename=str(client_path))
functions={node.name:node for node in tree.body if isinstance(node,ast.FunctionDef)}
assert "probe" in functions, "probe() not found in embedded Python"
returns=[
    node for node in ast.walk(functions["probe"])
    if isinstance(node,ast.Return) and node.value is not None and "protocol" in ast.dump(node.value)
]
assert len(returns)==1, "expected exactly one protocol-aware probe return"
code=compile(ast.Expression(body=returns[0].value),str(client_path),"eval")
assert eval(code,{},{"pong":{"status":"PONG","protocol":2}}) is True
print("BOOTSTRAP_PROBE_ACCEPTS_PROTOCOL_V2")
assert eval(code,{},{"pong":{"status":"PONG"}}) is False
print("BOOTSTRAP_PROBE_REJECTS_LEGACY_PONG")
assert eval(code,{},{"pong":{"status":"PONG","protocol":1}}) is False
print("BOOTSTRAP_PROBE_REJECTS_WRONG_PROTOCOL")
assert 'pong.optString("status") == "PONG" && pong.optInt("protocol", -1) == 2' in source
print("DIRECT_KOTLIN_PING_REQUIRES_PROTOCOL_V2")
