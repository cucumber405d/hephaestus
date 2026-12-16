#!/usr/bin/env bash
# The portal on kind: 27-backstage/scripts/e2e.py (needs python3 with PyYAML; after deploy-local.sh or bootstrap).
#   27-backstage/scripts/e2e.sh        (~2-5 min)
set -euo pipefail
cd "$(dirname "$0")/../.."   # repository root
py=$(command -v python3 || command -v python)
"$py" -c "import yaml" 2>/dev/null || "$py" -m pip install --quiet --user pyyaml
exec "$py" 27-backstage/scripts/e2e.py "$@"
