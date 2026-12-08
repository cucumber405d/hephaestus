#!/usr/bin/env python3
"""Static checks of the global review (phase A): heuristic finders for known problem classes across the repo.

Prints `path:line: class: text`, sorted, then `scanned N files, M findings`. Classes:
  waits     wait/retry loops (for ... seq / until, with break and sleep) that go on without a failure check
  images    container images tagged latest or untagged (compose, manifests, workflows, Dockerfile FROM)
  actions   GitHub Actions without a version or on a moving branch (main, master, HEAD)
  timeouts  workflow jobs without timeout-minutes (reusable-workflow calls excluded)
  scripts   shell scripts without set -e/-u near the top; tracked without the exec bit (git mode)
  docpaths  repo paths quoted in Markdown that do not exist
Heuristics: every finding is a candidate for a human look, not a verdict.
    python3 docs/review/scripts/scan.py [--root DIR] [--no-git] {all,waits,images,actions,timeouts,scripts,docpaths}
"""
import argparse
import os
import re
import subprocess
import sys
from pathlib import Path

SKIP_DIRS = ("target/", "node_modules/", "/superpowers/", "impacts/", "docs/review/scripts/test/fixtures/", "22-quality-gates/scripts/test/")
LOOP = re.compile(r"\b(for\s+\w+\s+in\s+\$\$?\(seq\b|until\s)")
CHECK = re.compile(r"exit\s+[1-9]|\bdie\b|\bfail\b|\|\|\s*\{|\|\|\s*(exit|return)|\breturn\s+1")
IMAGE = re.compile(r"^\s*-?\s*image:\s*[\"']?([^\"'\s#]+)")
FROM = re.compile(r"^\s*FROM\s+(?:--\S+\s+)*(\S+)", re.IGNORECASE)
USES = re.compile(r"^\s*-?\s*uses:\s*[\"']?([^\"'\s#]+)")
SETOPT = re.compile(r"^\s*set\s+-[a-z]*[eu]")
DOCPATH = re.compile(r"(?<![\w/.\-])((?:\d\d-[\w-]+|platform|docs|\.github|_template)/[\w./\-]+)")


def files(root: Path, use_git: bool) -> list[tuple[str, str]]:
    """(path, git mode or '') for every candidate file."""
    if use_git:
        out = subprocess.run(["git", "ls-files", "-s"], cwd=root, capture_output=True, text=True, check=True).stdout
        entries = [(line.split("\t", 1)[1], line.split()[0]) for line in out.splitlines()]
    else:
        entries = [(str(Path(d, f).relative_to(root)).replace(os.sep, "/"), "")
                   for d, _, fs in os.walk(root) for f in fs]
    return sorted(e for e in entries if not any(s in e[0] for s in SKIP_DIRS))


def waits(path: str, text: str):
    for m in LOOP.finditer(text):
        done = re.search(r"\bdone\b", text[m.end():])
        if not done:
            continue
        body = text[m.start(): m.end() + done.start()]
        if "break" not in body or "sleep" not in body or CHECK.search(body):
            continue
        after = text[m.end() + done.end():].replace("\\\n", " ").lstrip(" ;\t").split("\n")
        tail = after[0] + "\n" + next((a for a in after[1:] if a.strip()), "")
        if not CHECK.search(tail):
            yield text.count("\n", 0, m.start()) + 1, "wait loop goes on without a failure check"


def images(path: str, lines: list[str]):
    yaml = path.endswith((".yaml", ".yml"))
    docker = Path(path).name.startswith("Dockerfile")
    for n, line in enumerate(lines, 1):
        m = IMAGE.match(line) if yaml else FROM.match(line) if docker else None
        if not m:
            continue
        ref = m.group(1)
        if "/" not in ref and kustomized(path):
            continue   # bare name in a Kustomize base: the tag comes from kustomization.yaml (images:)
        if "{{" in ref or "$" in ref or ref.lower() == "scratch" or (docker and not "/" in ref and ref.islower() and ":" not in ref and ref in stages(lines)):
            continue
        name = ref.split("@")[0]
        if name.endswith(":latest"):
            yield n, f"{ref} uses latest"
        elif "@" not in ref and ":" not in name.rsplit("/", 1)[-1]:
            yield n, f"{ref} has no tag"


ROOT = Path(".")


def kustomized(path: str) -> bool:
    d = (ROOT / path).parent
    while d != ROOT.parent and d != d.parent:
        if (d / "kustomization.yaml").exists() or (d / "kustomization.yml").exists():
            return True
        if d == ROOT:
            break
        d = d.parent
    return False


def stages(lines: list[str]) -> set[str]:
    return {m.group(1).lower() for l in lines if (m := re.search(r"\bAS\s+(\S+)", l, re.IGNORECASE))}


def actions(path: str, lines: list[str]):
    for n, line in enumerate(lines, 1):
        m = USES.match(line)
        if not m or m.group(1).startswith(("./", "docker://")):
            continue
        ref = m.group(1)
        if "@" not in ref:
            yield n, f"{ref} without a version"
        elif ref.rsplit("@", 1)[1] in ("main", "master", "HEAD"):
            yield n, f"{ref} on a moving branch"


def timeouts(path: str, lines: list[str]):
    try:
        start = next(i for i, l in enumerate(lines) if l.rstrip() == "jobs:")
    except StopIteration:
        return
    jobs, current = [], None
    for i in range(start + 1, len(lines)):
        line = lines[i]
        if line and not line.startswith(" ") and not line.startswith("#"):
            break
        if re.match(r"^  [\w-]+:\s*$", line):
            current = [i + 1, line.strip()[:-1], False, False]
            jobs.append(current)
        elif current and re.match(r"^    timeout-minutes:", line):
            current[2] = True
        elif current and re.match(r"^    uses:", line):
            current[3] = True
    for n, name, timed, reusable in jobs:
        if not timed and not reusable:
            yield n, f"job {name} has no timeout-minutes"


def scripts(path: str, lines: list[str], mode: str):
    if Path(path).name.startswith("lib"):
        return   # sourced library: no exec bit, the caller's set options apply
    if not any(SETOPT.match(l) for l in lines[:15]):
        yield 1, "no set -e/-u (pipefail) near the top"
    if mode and mode != "100755":
        yield 1, f"tracked without the exec bit (mode {mode})"


def docpaths(path: str, lines: list[str], root: Path):
    """A path counts if it exists from the repo root, the subproject root or the Markdown file's directory."""
    bases = {root, (root / path).parent}
    if re.match(r"\d\d-|_template/", path):
        bases.add(root / path.split("/", 1)[0])
    seen = set()
    for n, line in enumerate(lines, 1):
        for m in DOCPATH.finditer(line):
            ref = m.group(1).rstrip(".,:;)`'\"")
            if any(c in ref for c in "*<>{}$") or ref.endswith("/...") or "/target/" in f"/{ref}" or (n, ref) in seen:
                continue
            seen.add((n, ref))
            if not any((b / ref).exists() for b in bases):
                yield n, f"{ref} does not exist"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("check", choices=["all", "waits", "images", "actions", "timeouts", "scripts", "docpaths"])
    ap.add_argument("--root", default=".")
    ap.add_argument("--no-git", action="store_true")
    a = ap.parse_args()
    root = Path(a.root).resolve()
    global ROOT
    ROOT = root
    want = lambda c: a.check in ("all", c)
    found, scanned = [], 0
    for path, mode in files(root, not a.no_git):
        p = root / path
        if not p.is_file():
            continue
        is_sh, is_yaml, is_md = path.endswith(".sh"), path.endswith((".yaml", ".yml")), path.endswith(".md")
        is_wf = is_yaml and path.startswith(".github/workflows/")
        if not (is_sh or is_yaml or is_md or Path(path).name.startswith("Dockerfile")):
            continue
        scanned += 1
        text = p.read_text(encoding="utf-8", errors="replace")
        lines = text.splitlines()
        hits = []
        if want("waits") and (is_sh or is_yaml):
            hits += [("waits", n, t) for n, t in waits(path, text)]
        if want("images") and not is_md and not is_sh:
            hits += [("images", n, t) for n, t in images(path, lines)]
        if want("actions") and (is_wf or path.startswith(".github/actions/")):
            hits += [("actions", n, t) for n, t in actions(path, lines)]
        if want("timeouts") and is_wf:
            hits += [("timeouts", n, t) for n, t in timeouts(path, lines)]
        if want("scripts") and is_sh:
            hits += [("scripts", n, t) for n, t in scripts(path, lines, mode)]
        if want("docpaths") and is_md:
            hits += [("docpaths", n, t) for n, t in docpaths(path, lines, root)]
        found += [(path, n, c, t) for c, n, t in hits]
    for path, n, c, t in sorted(found):
        print(f"{path}:{n}: {c}: {t}")
    print(f"scanned {scanned} files, {len(found)} findings")
    return 0


if __name__ == "__main__":
    sys.exit(main())
