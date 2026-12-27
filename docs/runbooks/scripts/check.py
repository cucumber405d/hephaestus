#!/usr/bin/env python3
"""Every alert has a runbook: each alerting rule in the repository carries a runbook_url to a file that exists in
docs/runbooks and is listed in its README, for that alert; every runbook belongs to an alert.

    check.py [repository root]
"""
import pathlib
import re
import sys

import yaml

BASE = "https://github.com/cucumber405d/hephaestus/blob/main/"
SKIP = {"target", "node_modules", ".git", "superpowers"}


def alerts(root):
    """(file, alert, runbook_url) of every alerting rule in a PrometheusRule manifest."""
    for path in sorted([*root.glob("[0-9]*/**/*.yaml"), *root.glob("platform/**/*.yaml")]):
        if SKIP & set(path.relative_to(root).parts):
            continue
        text = path.read_text(encoding="utf-8")
        if not re.search(r"^kind: PrometheusRule$", text, re.M):
            continue
        for document in yaml.safe_load_all(text):
            if not document or document.get("kind") != "PrometheusRule":
                continue
            for group in document["spec"]["groups"]:
                for rule in group["rules"]:
                    if "alert" in rule:
                        yield path.relative_to(root).as_posix(), rule["alert"], \
                            rule.get("annotations", {}).get("runbook_url", "")


def problems(root):
    folder = root / "docs/runbooks"
    registry = (folder / "README.md").read_text(encoding="utf-8")
    used, out = set(), []
    found = sorted(set(alerts(root)))
    if not found:
        out.append("no alerting rule found: the check looks in the wrong place")
    for path, alert, url in found:
        name = url.removeprefix(BASE + "docs/runbooks/")
        if not url:
            out.append(f"{path}: alert {alert} has no runbook_url")
        elif name == url or not (folder / name).is_file():
            out.append(f"{path}: the runbook of {alert} does not exist: {url}")
        elif not any(f"`{alert}`" in line and f"({name})" in line for line in registry.splitlines()):
            out.append(f"docs/runbooks/README.md: no row for {alert} and {name}")
        used.add(name)
    for file in sorted(folder.glob("*.md")):
        if file.name != "README.md" and file.name not in used:
            out.append(f"docs/runbooks/{file.name}: no alert points to it")
    return found, out


def main():
    root = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else pathlib.Path(__file__).resolve().parents[3]
    found, out = problems(root)
    for line in out:
        print(f"FAIL  {line}")
    if not out:
        print(f"ok    runbooks: {len(found)} alert(s), each with its runbook")
    return 1 if out else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main())
