#!/usr/bin/env bash
# The CI subset of 24: the capability probe of this runner's kernel (it may differ from the laptop's; the result
# replaces chaos/capability.txt in the CI workspace), then E1 (Supplier slow) and E2 (Supplier down).
#   24-chaos-engineering/scripts/chaos-ci.sh        (after scripts/deploy-local.sh)
set -euo pipefail
cd "$(dirname "$0")/.."   # 24-chaos-engineering
scripts/capability.sh
cat chaos/capability.txt
for id in E1 E2; do
    echo "==> $id"
    scripts/chaos.sh "$id"
done
echo "CHAOS CI OK"
