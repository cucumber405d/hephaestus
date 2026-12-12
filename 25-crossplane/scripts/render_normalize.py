#!/usr/bin/env python3
"""Normalizes "crossplane render" output (or an expected file) for comparison.

    render_normalize.py < documents.yaml

The first document is the composite: only its status (without conditions) is kept, its spec is the input. Of the
composed resources keeps apiVersion, kind, metadata.name and spec; drops everything
Crossplane adds (labels, annotations, owner references, generateName, conditions). Sorts the composite first, then by
kind and name. Prints YAML with sorted keys.
"""
import sys

import yaml


def normalize(doc):
    out = {"apiVersion": doc.get("apiVersion"), "kind": doc.get("kind"), "metadata": {"name": doc.get("metadata", {}).get("name")}}
    if "spec" in doc:
        out["spec"] = doc["spec"]
    status = {k: v for k, v in (doc.get("status") or {}).items() if k != "conditions"}
    if status and doc.get("apiVersion", "").startswith("platform.hephaestus.ibikus.de/"):
        out["status"] = status
    return out


def main():
    docs = [d for d in yaml.safe_load_all(sys.stdin) if d]
    first = normalize(docs[0])
    # The composite's spec is the input: compare only its status
    first.pop("spec", None)
    rest = sorted((normalize(d) for d in docs[1:]), key=lambda d: (d["kind"], d["metadata"]["name"] or ""))
    yaml.safe_dump_all([first] + rest, sys.stdout, sort_keys=True, default_flow_style=False)
    return 0


if __name__ == "__main__":
    sys.exit(main())
