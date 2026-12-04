#!/usr/bin/env bash
# Offline test of 21's Kyverno policies that need no registry (kyverno CLI in a container): see policy/kyverno-test.yaml.
set -euo pipefail
cd "$(dirname "$0")/../.."   # 21-supply-chain-secrets
source scripts/lib.sh
tool "$KYVERNO_CLI_IMAGE" test /w/scripts/test/policy --detailed-results
echo "policy test OK"
