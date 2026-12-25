#!/usr/bin/env bash
# The version of the contracts stands in several files; release-please changes the lines marked x-release-please-version.
# Checks that all of them say the same, that every marked file is in release-please-config.json and the other way round,
# and that the version is the one of .release-please-manifest.json.
#   scripts/check-version.sh [repository root]
set -euo pipefail
ROOT="${1:-$(cd "$(dirname "$0")/../.." && pwd)}"
PYTHONUTF8=1 python3 - "$ROOT" <<'PY'
import json, pathlib, re, sys
root = pathlib.Path(sys.argv[1])
package = "14-contracts-grpc/contracts"
manifest = json.loads((root / ".release-please-manifest.json").read_text())[package]
listed = set()
for entry in json.loads((root / "release-please-config.json").read_text())["packages"][package]["extra-files"]:
    path = entry["path"]
    listed.add(path.lstrip("/") if path.startswith("/") else f"{package}/{path}")
problems, marked = [], set()
for file in sorted((root / "14-contracts-grpc").rglob("*")):
    relative = file.relative_to(root).as_posix()
    if not file.is_file() or "/target/" in relative or "/docs/" in relative or "/scripts/" in relative:
        continue
    for line in file.read_text(encoding="utf-8", errors="replace").splitlines():
        if "x-release-please-version" in line:
            marked.add(relative)
            version = re.search(r"\d+\.\d+\.\d+", line)
            if not version or version[0] != manifest:
                problems.append(f"{relative}: {version[0] if version else 'no version'}, the manifest says {manifest}")
problems += [f"{p}: marked, but not in release-please-config.json" for p in sorted(marked - listed)]
problems += [f"{p}: in release-please-config.json, but nothing is marked" for p in sorted(listed - marked)]
for problem in problems:
    print("FAIL  " + problem)
if not problems:
    print(f"ok    contracts {manifest} in {len(marked)} files")
sys.exit(1 if problems else 0)
PY
