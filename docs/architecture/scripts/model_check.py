"""Compares the exported Structurizr model with the repository: python3 model_check.py <repository> <workspace.json>

Numbers in square brackets name subprojects. Reported are: a number without a directory; a container without numbers,
without the property "code", or whose "code" is in none of the files of a named subproject; a relationship without
numbers; a topic, host, path or gRPC service of a relationship that a named subproject does not contain; a container on
no view. "a, b [10, 11]; c [15]": a and b must be in 10 and in 11, c in 15.

Not checked: the direction of an arrow and what it means. Relationships of the whole system are summaries, skipped.
"""

import json
import os
import re
import sys
from pathlib import Path

SLICES = re.compile(r"\[(\d\d(?:, \d\d)*)\]")
NAMES = re.compile(r"(?<![\w./-])(?:[a-z][a-z-]*(?:\.[a-z][a-z-]*)+|/[a-z][\w-]*(?:/[\w-]+)+|[A-Z]\w+Service)\b")
SKIPPED_DIRS = {"docs", "test", "tests", "target", "node_modules", "build", ".git", ".build"}
TEXT = {".java", ".yaml", ".yml", ".json", ".properties", ".sql", ".proto", ".sh", ".conf", ".xml", ".toml", ".tpl"}
# 05 is the shared platform: its manifests live in platform/
EXTRA_DIRS = {"05": ["platform"]}


class Repository:
    def __init__(self, root):
        self.root = root
        self.dirs = {d.name[:2]: d for d in sorted(root.iterdir()) if d.is_dir() and re.match(r"\d\d-", d.name)}
        self.texts = {}

    def text(self, number):
        if number not in self.texts:
            roots = [self.dirs[number], *(self.root / extra for extra in EXTRA_DIRS.get(number, []))]
            parts = []
            for root in roots:
                for directory, names, files in os.walk(root):
                    names[:] = [n for n in names if n not in SKIPPED_DIRS]
                    parts += [Path(directory, f).read_text("utf-8", "replace") for f in files if Path(f).suffix in TEXT]
            self.texts[number] = "\n".join(parts)
        return self.texts[number]

    def contains(self, number, name):
        return re.search(rf"(?<![\w.-]){re.escape(name)}(?![\w-]|\.\w)", self.text(number)) is not None


def numbers(text):
    return [n for group in SLICES.findall(text) for n in group.split(", ")]


def check(root, workspace):
    repo, problems = Repository(root), []
    model, views = workspace["model"], workspace["views"]
    systems = model["softwareSystems"]
    containers = [c for s in systems for c in s.get("containers", [])]
    names = {e["id"]: e["name"] for e in [*model["people"], *systems, *containers]}
    whole = {s["id"] for s in systems if s.get("containers")}

    def known(label, text):
        for n in numbers(text):
            if n not in repo.dirs:
                problems.append(f"{label}: no subproject {n}")
        return [n for n in numbers(text) if n in repo.dirs]

    for system in systems:
        known(system["name"], system.get("description", ""))

    shown = {e["id"] for kind in ("containerViews", "dynamicViews") for v in views.get(kind, []) for e in v["elements"]}
    for c in containers:
        code = c.get("properties", {}).get("code")
        if not code:
            problems.append(f'{c["name"]}: no property "code"')
        if not numbers(c["description"]):
            problems.append(f'{c["name"]}: no subproject in the description')
        for n in known(c["name"], c["description"]):
            if code and code not in repo.text(n):
                problems.append(f'{c["name"]}: {code} is not in {repo.dirs[n].name}')
        if c["id"] not in shown:
            problems.append(f'{c["name"]}: on no container or dynamic view')

    relationships = 0
    for e in [*model["people"], *systems, *containers]:
        for r in e.get("relationships", []):
            # Lifted by Structurizr from another relationship, or written for the whole system
            if r.get("linkedRelationshipId") or {r["sourceId"], r["destinationId"]} & whole:
                continue
            relationships += 1
            text = r.get("description", "")
            label = f'{names[r["sourceId"]]} -> {names[r["destinationId"]]}'
            if not numbers(text):
                problems.append(f"{label}: no subproject in the description")
            for part in text.split(";"):
                for n in known(label, part):
                    for name in NAMES.findall(part):
                        if not repo.contains(n, name):
                            problems.append(f"{label}: {name} is not in {repo.dirs[n].name}")
    return problems, len(containers), relationships


def main():
    sys.stdout.reconfigure(encoding="utf-8")
    problems, containers, relationships = check(Path(sys.argv[1]), json.loads(Path(sys.argv[2]).read_text("utf-8")))
    for problem in problems:
        print(f"FAIL  {problem}")
    if problems:
        print(f"MODEL FAIL: {len(problems)} problem(s)")
        return 1
    print(f"ok    {containers} containers and {relationships} relationships match the repository")
    return 0


if __name__ == "__main__":
    sys.exit(main())
