#!/usr/bin/env bash
# Tests of licence_check.py on small SBOMs: what must pass passes, and every rule of the policy is shown to fail (a
# GPL-only library first). Uses the real policy.json, so loosening the policy turns this red. No Maven, about 2 seconds.
#   22-quality-gates/licences/fixture-test.sh        (needs python3)
set -euo pipefail

cd "$(dirname "$0")"
export PYTHONUTF8=1
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# sbom <licenses JSON>: one component org.example:lib in the shape the CycloneDX Maven plugin writes
sbom() {
    cat > "$work/bom.json" <<JSON
{"bomFormat": "CycloneDX", "specVersion": "1.6", "components": [
  {"type": "library", "group": "org.example", "name": "lib", "version": "1.0", "licenses": $1}]}
JSON
}
exceptions() { printf '{"exceptions": [%s]}\n' "$1" > "$work/exceptions.json"; }
check() { python3 licence_check.py --exceptions "$work/exceptions.json" "$@" "$work/bom.json" 2>&1; }
passes() {   # passes <what> [option]
    local what=$1; shift
    if ! out=$(check "$@"); then echo "FAIL  refused, must pass: $what" >&2; echo "$out" >&2; exit 1; fi
}
fails() {   # fails <what> <text that must be reported> [option]
    local what=$1 text=$2; shift 2
    if out=$(check "$@"); then echo "FAIL  passed, must be refused: $what" >&2; echo "$out" >&2; exit 1; fi
    grep -qF -- "$text" <<< "$out" || { echo "FAIL  $what: not reported: $text" >&2; echo "$out" >&2; exit 1; }
}
id() { printf '[{"license": {"id": "%s"}}]' "$1"; }
name() { printf '[{"license": {"name": "%s"}}]' "$1"; }
expression() { printf '[{"expression": "%s"}]' "$1"; }

exceptions ""

# --- a single licence
sbom "$(id GPL-2.0-only)"; fails "GPL only" "org.example:lib:1.0: GPL-2.0-only is refused"
sbom "$(id GPL-3.0-or-later)"; fails "GPL-3.0-or-later" "is refused"
sbom "$(name 'GNU General Public License, version 2')"; fails "GPL as free text" "GPL-2.0-only is refused"
sbom "$(id AGPL-3.0-only)"; fails "AGPL" "is refused"
sbom "$(id SSPL-1.0)"; fails "SSPL" "is refused"
sbom "$(id LGPL-2.1-only)"; fails "LGPL without an exception" "LGPL-2.1-only is not on the allow list"
sbom "$(id BSD-4-Clause)"; fails "BSD with the advertising clause" "BSD-4-Clause is not on the allow list"
sbom "$(name 'Our Own Licence')"; fails "an unknown name" "unknown licence 'Our Own Licence'"
sbom "[]"; fails "no licence" "no licence declared"
for spelling in "Apache 2.0" "Apache License, Version 2.0" "The Apache Software License, Version 2.0" \
    "ASL 2.0" "apache license version 2.0" "Apache-2.0"; do
    sbom "$(name "$spelling")"; passes "spelling '$spelling'"
done
for allowed in MIT EPL-2.0 GPL-2.0-with-classpath-exception; do sbom "$(id "$allowed")"; passes "$allowed"; done
echo "ok    single licences: GPL, AGPL, SSPL, LGPL, unknown and missing are refused; spellings of Apache-2.0 pass"

# --- a choice and a combination
sbom '[{"license": {"id": "GPL-2.0-only"}}, {"license": {"id": "MIT"}}]'; passes "two entries in the POM: a choice"
sbom '[{"license": {"id": "GPL-2.0-only"}}, {"license": {"id": "AGPL-3.0-only"}}]'; fails "a choice of two refused" "is refused"
sbom "$(expression '(GPL-2.0-only OR Apache-2.0)')"; passes "OR"
sbom "$(expression 'GPL-2.0-only AND Apache-2.0')"; fails "AND needs both" "GPL-2.0-only is refused"
sbom "$(expression 'MIT AND BSD-3-Clause')"; passes "AND of two allowed"
sbom "$(expression 'MIT OR Apache-2.0 AND GPL-2.0-only')"; passes "AND binds stronger than OR"
sbom "$(expression '(MIT OR Apache-2.0) AND GPL-2.0-only')"; fails "parentheses" "GPL-2.0-only is refused"
sbom "$(expression 'GPL-2.0-only WITH Classpath-exception-2.0')"; passes "WITH Classpath exception"
sbom "$(expression 'GPL-2.0-only WITH Bison-exception-2.2')"; fails "another exception is not the Classpath one" "is not on the allow list"
sbom "$(expression 'MIT OR')"; fails "a broken expression" "cannot read"
echo "ok    OR needs one allowed licence, AND needs all, WITH is part of the licence"

# --- the exceptions file
sbom "$(id LGPL-2.1-only)"
exceptions '{"component": "org.example:lib", "declared": "LGPL-2.1-only", "accept": ["LGPL-2.1-only"], "reason": "separate JAR"}'
passes "an accepted LGPL"
exceptions '{"component": "org.example:lib", "declared": "LGPL-2.1-only", "accept": ["LGPL-2.1-only"], "reason": " "}'
fails "an exception without a reason" "needs a reason"
exceptions '{"component": "org.example:lib", "declared": "MIT", "accept": ["LGPL-2.1-only"], "reason": "x"}'
fails "the declared licence has changed since" "LGPL-2.1-only is not on the allow list"
exceptions '{"component": "org.example:other", "declared": "MIT", "licence": "MIT", "reason": "x"}'
sbom "$(id MIT)"
passes "an unused exception in a partial run"
fails "an unused exception in a complete run" "org.example:other: unused exception" --complete
sbom "$(id AGPL-3.0-only)"
exceptions '{"component": "org.example:lib", "declared": "AGPL-3.0-only", "accept": ["AGPL-3.0-only"], "reason": "x"}'
fails "a refused licence cannot be accepted" "AGPL-3.0-only is refused and cannot be accepted"
sbom "$(id BSD-4-Clause)"
exceptions '{"component": "org.example:lib", "declared": "BSD-4-Clause", "licence": "BSD-3-Clause", "reason": "text read"}'
passes "a corrected licence"
exceptions '{"component": "org.example:lib", "declared": "BSD-4-Clause", "licence": "BSD-3-Clause AND GPL-2.0-only", "reason": "x"}'
fails "a correction is checked too" "GPL-2.0-only is refused"
echo "ok    exceptions: a reason is required, they end when the declared licence changes, refused stays refused"

# --- the input
exceptions ""
echo '{"bomFormat": "CycloneDX", "components": []}' > "$work/bom.json"; fails "an empty SBOM" "no components"
echo '{}' > "$work/bom.json"; fails "not an SBOM" "not a CycloneDX"
rm "$work/bom.json"; fails "a missing SBOM" "cannot read"
echo "ok    an empty, foreign or missing SBOM fails"
echo "LICENCE FIXTURES OK"
