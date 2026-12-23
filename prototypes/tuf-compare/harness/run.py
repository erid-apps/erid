"""Uso: [POC_RESULTS=fixes] python harness/run.py {test|b|btime|fix} BIN [BIN...]

Cada ejecución escribe en un directorio nuevo; nunca se sobrescribe un resultado anterior.
"""

import concurrent.futures
import hashlib
import json
import os
import platform
import subprocess
import sys
from datetime import datetime, timezone
from pathlib import Path

root = Path(__file__).resolve().parent.parent
SUITES = {"fix": "test_fixes", "test": "test_poc", "b": "test_block_b", "btime": "test_block_b_timeouts"}
if len(sys.argv) < 3 or sys.argv[1] not in SUITES:
    sys.exit(__doc__)
mode, binaries = sys.argv[1], sys.argv[2:]

stamp = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%SZ")
out = root / "results" / os.environ.get("POC_RESULTS", "block-b") / f"{stamp}-{mode}"
out.mkdir(parents=True)


def digest(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def version(*command):
    return subprocess.run(command, capture_output=True, text=True).stdout.strip()


sources = sorted(p for d in ("go", "rust", "harness") for p in (root / d).rglob("*")
                 if p.is_file() and "__pycache__" not in p.parts)
(out / "env.json").write_text(json.dumps({
    "command": ["python", "harness/run.py", *sys.argv[1:]],
    "utc": stamp,
    "system": platform.platform(),
    "python": platform.python_version(),
    "go": version("go", "version"),
    "rustc": version("rustc", "--version"),
    "nixpkgs": json.loads((root / "flake.lock").read_text())["nodes"]["nixpkgs"]["locked"]["rev"],
    "binaries": {Path(b).name: digest(b) for b in binaries},
    "sources": {str(p.relative_to(root)): digest(p) for p in sources},
}, indent=2) + "\n")


def run(binary):
    name = Path(binary).name
    env = dict(os.environ, POC_BIN=str(Path(binary).resolve()),
               POC_OBSERVATIONS=str(out / f"observations-{name}.json"), PYTHONDONTWRITEBYTECODE="1")
    result = subprocess.run([sys.executable, "-m", "unittest", "-v", SUITES[mode]],
                            cwd=root / "harness", env=env, capture_output=True, text=True)
    (out / f"{name}.log").write_text(result.stderr)
    return name, result


# Las pruebas de plazos pasan el tiempo esperando: se ejecutan a la vez.
with concurrent.futures.ThreadPoolExecutor(len(binaries) if mode == "btime" else 1) as pool:
    results = list(pool.map(run, binaries))
status = 0
for name, result in results:
    print(f"== {name}")
    print("\n".join(result.stderr.strip().splitlines()[-3:]))
    status |= result.returncode
print(f"resultados: {out.relative_to(root)}")
sys.exit(status)
