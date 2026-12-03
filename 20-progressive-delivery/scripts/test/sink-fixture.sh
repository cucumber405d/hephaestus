#!/usr/bin/env bash
# Self-test of sink_match (scripts/lib.sh): a page notification with a status is matched within one webhook body,
# never by pieces of different notifications in the same log window.
set -euo pipefail
cd "$(dirname "$0")/.."   # scripts
source ./lib.sh
fail() { echo "FAIL  $*" >&2; exit 1; }
sink_match firing < test/sink-fixture/page-firing.txt || fail "page firing not seen"
if sink_match resolved < test/sink-fixture/page-firing.txt; then fail "resolved seen in a firing-only log"; fi
if sink_match resolved < test/sink-fixture/page-firing-ticket-resolved.txt; then
    fail "page firing + ticket resolved taken for a resolved page"
fi
sink_match resolved < test/sink-fixture/page-resolved.txt || fail "page resolved not seen"
echo "sink fixture OK"
