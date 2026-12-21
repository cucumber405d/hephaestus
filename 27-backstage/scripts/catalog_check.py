#!/usr/bin/env python3
"""Checks that the portal's catalog tells the truth about the repository.

    catalog_check.py <repo-root>

Every subproject directory (NN-name) has a Component of the same name and every Component names an existing
directory; kind/name pairs are unique; exactly the directories in techdocs.list carry backstage.io/techdocs-ref;
an API whose definition links to this repository's main branch names an existing file; every API a Component
provides or consumes is declared.
Prints "CATALOG OK" or one line per problem and exits 1.
"""
import pathlib
import re
import sys

import yaml

SUBPROJECT = re.compile(r"^\d\d-[a-z0-9-]+$")
REPO_BLOB = "https://github.com/cucumber405d/hephaestus/blob/main/"


def load_entities(catalog_dir):
    entities = []
    for path in sorted(catalog_dir.glob("*.yaml")):
        for doc in yaml.safe_load_all(path.read_text(encoding="utf-8")):
            if doc:
                entities.append((path.name, doc))
    return entities


def techdocs_dirs(list_file):
    lines = list_file.read_text(encoding="utf-8").splitlines()
    return {line.strip() for line in lines if line.strip() and not line.startswith("#")}


def check(root):
    root = pathlib.Path(root)
    base = root / "27-backstage"
    entities = load_entities(base / "catalog")
    problems = []
    seen = set()
    for file, e in entities:
        key = (e.get("kind"), e.get("metadata", {}).get("name"))
        if key in seen:
            problems.append(f"duplicate {key[0]} {key[1]} ({file})")
        seen.add(key)
    subprojects = {p.name for p in root.iterdir() if p.is_dir() and SUBPROJECT.match(p.name)}
    components = {e["metadata"]["name"]: e for _, e in entities if e.get("kind") == "Component"}
    for name in sorted(subprojects - components.keys()):
        problems.append(f"subproject {name} has no Component")
    for name in sorted(components.keys() - subprojects - {"hephaestus"}):
        problems.append(f"Component {name} names no subproject directory")
    wanted = techdocs_dirs(base / "techdocs.list")
    for name, e in components.items():
        has = "backstage.io/techdocs-ref" in e.get("metadata", {}).get("annotations", {})
        folder = "." if name == "hephaestus" else name
        if has and folder not in wanted:
            problems.append(f"Component {name} has techdocs-ref but is not in techdocs.list")
        if not has and folder in wanted:
            problems.append(f"Component {name} is in techdocs.list but has no techdocs-ref")
    apis = {e["metadata"]["name"]: e for _, e in entities if e.get("kind") == "API"}
    for name, e in sorted(apis.items()):
        text = (e.get("spec", {}).get("definition") or {})
        url = text.get("$text", "") if isinstance(text, dict) else ""
        if url.startswith(REPO_BLOB):
            path = url[len(REPO_BLOB):]
            if not (root / path).is_file():
                problems.append(f"API {name}: definition {path} does not exist")
    for name, e in sorted(components.items()):
        spec = e.get("spec", {})
        for relation in ("providesApis", "consumesApis"):
            for api in spec.get(relation) or []:
                if api not in apis:
                    verb = "provides" if relation == "providesApis" else "consumes"
                    problems.append(f"Component {name} {verb} unknown API {api}")
    return problems


def main():
    problems = check(sys.argv[1] if len(sys.argv) > 1 else ".")
    for p in problems:
        print("FAIL", p)
    if problems:
        return 1
    print("CATALOG OK")
    return 0


if __name__ == "__main__":
    sys.exit(main())
