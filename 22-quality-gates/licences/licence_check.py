"""Checks the licences in CycloneDX SBOMs against policy.json and exceptions.json (ADR-0048).

    python3 licence_check.py [--complete] [--exceptions FILE] SBOM...

A component passes when its licence expression is satisfied by the allow list: OR needs one side, AND needs both, WITH
belongs to the licence. Several licences in one POM are a choice (the Maven POM reference defines it so). An entry in
exceptions.json either corrects the declared licence ("licence", checked like any other) or accepts, for one component,
a licence that is not on the list ("accept"); it holds only while the declared licence is the one it names. A licence
under "refused" cannot be accepted. --complete: the SBOMs cover all subprojects, so an unused exception is an error.

Engineering policy, not legal advice. The SBOM repeats what the POMs declare; nobody reads the JARs here.
"""

import argparse
import json
import re
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
TOKEN = re.compile(r"\(|\)|[^\s()]+")


class Unreadable(Exception):
    pass


def key(name):
    """'The Apache License, Version 2.0' and 'apache license version 2.0' are the same name."""
    text = re.sub(r"[,.;]?\s+|\bv\.\s*|,", " ", name.strip().lower())
    return re.sub(r"^the ", "", re.sub(r"\s+", " ", text)).strip()


class Policy:
    def __init__(self, policy):
        self.allowed, self.refused = set(policy["allowed"]), policy["refused"]
        known = [*policy["allowed"], *policy["refused"], *policy["names"]]
        self.names = {key(licence): licence for licence in known}
        for licence, names in policy["names"].items():
            for name in names:
                if self.names.setdefault(key(name), licence) != licence:
                    raise SystemExit(f"policy.json: '{name}' stands for two licences")

    def canonical(self, name):
        return self.names.get(key(name), name)

    def problems(self, tree, accepted=frozenset()):
        """Why the expression is not satisfied; empty when it is."""
        operator, *parts = tree
        if operator == "licence":
            licence = parts[0]
            if licence in self.refused:
                return [f"{licence} is refused ({self.refused[licence]})"]
            if licence in self.allowed or licence in accepted:
                return []
            return [f"{licence} is not on the allow list"]
        found = [self.problems(part, accepted) for part in parts]
        if operator == "OR" and any(not problems for problems in found):
            return []
        return [problem for problems in found for problem in problems]


def parse(expression, policy):
    """SPDX expression -> ("licence", id) | ("OR", a, b) | ("AND", a, b); AND binds stronger than OR."""
    tokens = TOKEN.findall(expression)

    def next_token():
        if not tokens:
            raise Unreadable(f"cannot read the expression '{expression}'")
        return tokens.pop(0)

    def operator(word):
        if tokens and tokens[0].upper() == word:
            tokens.pop(0)
            return True
        return False

    def single():
        token = next_token()
        if token == "(":
            inner = either()
            if next_token() != ")":
                raise Unreadable(f"cannot read the expression '{expression}'")
            return inner
        if token == ")" or token.upper() in ("AND", "OR", "WITH"):
            raise Unreadable(f"cannot read the expression '{expression}'")
        licence = policy.canonical(token)
        if operator("WITH"):
            licence = policy.canonical(f"{licence} WITH {next_token()}")
        return ("licence", licence)

    def both():
        left = single()
        while operator("AND"):
            left = ("AND", left, single())
        return left

    def either():
        left = both()
        while operator("OR"):
            left = ("OR", left, both())
        return left

    tree = either()
    if tokens:
        raise Unreadable(f"cannot read the expression '{expression}'")
    return tree


def declared(component):
    """The licences as the SBOM states them, as one text; several entries are a choice."""
    found = []
    for entry in component.get("licenses") or []:
        licence = entry.get("license", {})
        found.append(entry.get("expression") or licence.get("id") or licence.get("name") or "?")
    return " OR ".join(found)


def tree_of(component, policy):
    trees = []
    for entry in component.get("licenses") or []:
        licence = entry.get("license", {})
        if "expression" in entry:
            trees.append(parse(entry["expression"], policy))
        elif licence.get("id"):
            trees.append(("licence", policy.canonical(licence["id"])))
        else:
            # free text: never taken apart ("X and Y" in a name is no expression), it is known or it is not
            name = licence.get("name") or "?"
            if key(name) not in policy.names:
                raise Unreadable(f"unknown licence '{name}': read its text, then names or exceptions")
            trees.append(("licence", policy.canonical(name)))
    if not trees:
        raise Unreadable("no licence declared")
    tree = trees[0]
    for other in trees[1:]:
        tree = ("OR", tree, other)
    return tree


def read_exceptions(path, policy):
    entries, problems = {}, []
    for entry in json.loads(Path(path).read_text("utf-8"))["exceptions"]:
        component = entry.get("component", "?")
        if not entry.get("reason", "").strip():
            problems.append(f"{component}: an exception needs a reason")
        if ("licence" in entry) == ("accept" in entry):
            problems.append(f"{component}: an exception has either 'licence' or 'accept'")
        for licence in entry.get("accept", []):
            if policy.canonical(licence) in policy.refused:
                problems.append(f"{component}: {policy.canonical(licence)} is refused and cannot be accepted")
        if component in entries:
            problems.append(f"{component}: two exceptions")
        entries[component] = entry
    return entries, problems


def components_of(path):
    try:
        bom = json.loads(Path(path).read_text("utf-8"))
    except (OSError, ValueError) as error:
        raise Unreadable(f"{path}: cannot read: {error}") from None
    if bom.get("bomFormat") != "CycloneDX":
        raise Unreadable(f"{path}: not a CycloneDX SBOM")
    if not bom.get("components"):
        raise Unreadable(f"{path}: no components")
    return bom["components"]


def main():
    arguments = argparse.ArgumentParser(description="Licences of SBOMs against the allow list")
    arguments.add_argument("--complete", action="store_true")
    arguments.add_argument("--exceptions", default=HERE / "exceptions.json")
    arguments.add_argument("sboms", nargs="+")
    options = arguments.parse_args()
    policy = Policy(json.loads((HERE / "policy.json").read_text("utf-8")))
    exceptions, problems = read_exceptions(options.exceptions, policy)

    seen, used, choices, licences = {}, set(), {}, {}
    for path in options.sboms:
        try:
            for component in components_of(path):
                name = f"{component.get('group', '')}:{component['name']}"
                seen.setdefault((f"{name}:{component.get('version', '')}", declared(component)), (name, component))
        except Unreadable as error:
            problems.append(str(error))

    for (coordinates, statement), (name, component) in sorted(seen.items()):
        exception = exceptions.get(name, {})
        if exception.get("declared") != statement:
            exception = {}   # none, or the declared licence has changed since it was written
        else:
            used.add(name)
        accepted = {policy.canonical(licence) for licence in exception.get("accept", [])}
        try:
            corrected = exception.get("licence")
            tree = parse(corrected, policy) if corrected else tree_of(component, policy)
        except Unreadable as error:
            problems.append(f"{coordinates}: {error}")
            continue
        found = policy.problems(tree, accepted)
        problems += [f"{coordinates}: {problem}" for problem in found]
        licences[statement] = licences.get(statement, 0) + 1
        if tree[0] == "OR" and not found and any(policy.problems(part) for part in tree[1:]):
            choices.setdefault(statement, []).append(coordinates)

    if options.complete:
        problems += [f"{name}: unused exception, remove it" for name in exceptions if name not in used]

    for statement, count in sorted(licences.items(), key=lambda item: (-item[1], item[0])):
        print(f"      {count:4}  {statement}")
    for statement, names in sorted(choices.items()):
        print(f"note  {statement}: allowed only because one can choose ({', '.join(names)})")
    for problem in problems:
        print(f"FAIL  {problem}")
    if problems:
        return 1
    print(f"ok    {len(seen)} components in {len(options.sboms)} SBOMs, {len(used)} by an exception")
    return 0


if __name__ == "__main__":
    sys.exit(main())
