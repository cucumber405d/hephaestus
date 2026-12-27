#!/usr/bin/env bash
# What the dev container promises: every tool of docs/start.md answers, Docker runs a container and sees the files here.
set -euo pipefail
cd "$(dirname "$0")/.."   # repository root
fail() { echo "FAIL  $*" >&2; exit 1; }
[[ "$(java --version 2>/dev/null)" == "openjdk 25"* ]] || fail "JDK 25"
for tool in "docker compose version" "docker buildx version" "kind version" "kubectl version --client" "helm version --short" \
    "gh --version" "shellcheck --version" "python3 -c 'import yaml'" "./mvnw -q -N validate"; do
    bash -c "$tool" >/dev/null 2>&1 || fail "$tool"
    echo "ok    $tool"
done
[ "$(id -u)" != 0 ] || fail "the user is root"
docker run --rm -v "$PWD:/w:ro" "${CHECK_IMAGE:-busybox:1.37}" test -f /w/CLAUDE.md || fail "a container does not see the repository"
echo "dev container OK"
