#!/usr/bin/env python3
"""Mechanical Twelve-Factor rules for every Spring Boot service and every manifest of the repository.

The audit (docs/twelve-factor-audit.md) explains each factor; this check keeps the parts a machine can see from
regressing. For every src/main/resources/application.yaml (profiles application-*.yaml are local overrides):

  III  Config        no hard-coded localhost / 127.0.0.1: only as the default of ${ENV:...}
  VII  Port binding  server.port from ${PORT...}
  IX   Disposability server.shutdown graceful, spring.lifecycle.timeout-per-shutdown-phase,
                     management.endpoint.health.probes.enabled
  XI   Logs          logging.structured.format.console: ecs (JSON event stream on stdout)
  XII  Admin         spring.jpa.hibernate.ddl-auto never update/create/create-drop: the schema is Flyway's

and for every YAML manifest: a Secret with literal values (data / stringData) only in the files listed in
ALLOWED_SECRETS, each with the reason it is in Git (III).

  python3 22-quality-gates/scripts/test/twelve_factor_check.py [repository root]
Exit status 1 and one line per problem when a rule is broken.
"""
import functools
import re
import subprocess
import sys
from pathlib import Path

import yaml

# Secrets with literal values that are in Git on purpose; the audit lists them as accepted simplifications
ALLOWED_SECRETS = {
    "07-security/k8s/oauth2-secrets.yaml": "learning cluster: client secrets marked local-only; the way without: 21",
    "07-security/k8s/redis.yaml": "learning cluster: the session store's password marked local-only; the way without: 21",
    "15-cdc-debezium/k8s/app/secrets.yaml": "learning cluster: the Debezium user's dev password; the way without: 21",
    "21-supply-chain-secrets/k8s/secrets/seed.yaml": "the seed 21 loads into OpenBao to show External Secrets",
    "21-supply-chain-secrets/k8s/secrets/openbao.yaml": "OpenBao dev-mode root token of the demo",
    "21-supply-chain-secrets/k8s/keycloak/secrets.yaml": "ExternalSecret and SecretStore, no literal secret",
    "21-supply-chain-secrets/scripts/gate-declarative/gate.yaml": "the admission demo's test fixture",
}
SKIP_DIRS = {"node_modules", "target", ".git", "build"}
LOCAL = re.compile(r"\b(localhost|127\.0\.0\.1)\b")
ENV_DEFAULT = re.compile(r"\$\{[A-Za-z0-9_.-]+:[^}]*\}")


def walk(root, pattern):
    for path in sorted(root.rglob(pattern)):
        if not SKIP_DIRS.intersection(path.relative_to(root).parts) and in_git(root, path):
            yield path


def get(tree, dotted):
    for key in dotted.split("."):
        if not isinstance(tree, dict) or key not in tree:
            return None
        tree = tree[key]
    return tree


def scalars(tree):
    if isinstance(tree, dict):
        for value in tree.values():
            yield from scalars(value)
    elif isinstance(tree, list):
        for value in tree:
            yield from scalars(value)
    elif isinstance(tree, str):
        yield tree


def check_service(root, path):
    name = path.relative_to(root).as_posix()
    config = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    problems = []
    port = str(get(config, "server.port") or "")
    if not port.startswith("${PORT"):
        problems.append(f"{name}: VII server.port must come from ${{PORT}}, is {port or 'unset'}")
    if get(config, "server.shutdown") != "graceful":
        problems.append(f"{name}: IX server.shutdown must be graceful")
    if get(config, "spring.lifecycle.timeout-per-shutdown-phase") is None:
        problems.append(f"{name}: IX spring.lifecycle.timeout-per-shutdown-phase is missing")
    if get(config, "management.endpoint.health.probes.enabled") is not True:
        problems.append(f"{name}: IX management.endpoint.health.probes.enabled must be true")
    if get(config, "logging.structured.format.console") != "ecs":
        problems.append(f"{name}: XI logging.structured.format.console must be ecs")
    ddl = get(config, "spring.jpa.hibernate.ddl-auto")
    if ddl in ("update", "create", "create-drop"):
        problems.append(f"{name}: XII spring.jpa.hibernate.ddl-auto {ddl}: the schema belongs to Flyway")
    for value in scalars(config):
        if LOCAL.search(ENV_DEFAULT.sub("", value)):
            problems.append(f"{name}: III hard-coded address {value!r}: use ${{ENV:default}}")
    return problems


def check_secrets(root):
    problems = []
    for path in walk(root, "*.yaml"):
        name = path.relative_to(root).as_posix()
        try:
            documents = list(yaml.safe_load_all(path.read_text(encoding="utf-8")))
        except yaml.YAMLError:
            continue  # templates (Helm, Go) are not plain YAML
        for doc in documents:
            if isinstance(doc, dict) and doc.get("kind") == "Secret" and (doc.get("data") or doc.get("stringData")):
                if name not in ALLOWED_SECRETS:
                    secret = (doc.get("metadata") or {}).get("name")
                    problems.append(f"{name}: III Secret {secret} with literal values in Git (allow it in ALLOWED_SECRETS"
                                    f" with a reason, or use External Secrets as in 21)")
    return problems


@functools.cache
def git_files(root):
    """Files under root that Git tracks or would add (not ignored), as POSIX paths.

    None outside a work tree: the fixtures are checked whole.
    """
    try:
        command = ["git", "-C", str(root), "ls-files", "-z", "--cached", "--others", "--exclude-standard"]
        listing = subprocess.run(command, capture_output=True, check=True)
    except (OSError, subprocess.CalledProcessError):
        return None
    return frozenset(listing.stdout.decode("utf-8").split("\0"))


def in_git(root, path):
    """Only what Git sees counts: ignored local copies (old checkouts, build output) are skipped."""
    files = git_files(root)
    return files is None or path.relative_to(root).as_posix() in files


def main():
    root = Path(sys.argv[1] if len(sys.argv) > 1 else ".").resolve()
    services = list(walk(root, "src/main/resources/application.yaml"))
    problems = [p for path in services for p in check_service(root, path)] + check_secrets(root)
    for problem in problems:
        print(problem)
    if problems:
        print(f"TWELVE-FACTOR FAIL: {len(problems)} problem(s) in {len(services)} services")
        return 1
    print(f"TWELVE-FACTOR OK: {len(services)} services")
    return 0


if __name__ == "__main__":
    sys.exit(main())
