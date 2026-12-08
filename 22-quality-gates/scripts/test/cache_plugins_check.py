#!/usr/bin/env python3
"""Every workflow job that saves the Maven cache (maven-cache action with save "true") also resolves the plugins of
the build (dependency:resolve-plugins): plugins used only by later jobs (Jib in images/e2e) then come from the cache
instead of Maven Central (HTTP 429 when many workflows run at once).
    python3 22-quality-gates/scripts/test/cache_plugins_check.py
"""
import sys
from pathlib import Path

import yaml

failures, savers = [], 0
for wf in sorted(Path(".github/workflows").glob("*.yml")):
    for name, job in (yaml.safe_load(wf.read_text(encoding="utf-8")).get("jobs") or {}).items():
        steps = job.get("steps") or []
        saves = any(s.get("uses") == "./.github/actions/maven-cache" and str((s.get("with") or {}).get("save")) == "true"
                    for s in steps)
        if not saves:
            continue
        savers += 1
        if not any("./mvnw" in str(s.get("run", "")) and "dependency:resolve-plugins" in str(s.get("run", ""))
                   for s in steps):
            failures.append(f"{wf.name}: job {name} saves the Maven cache without dependency:resolve-plugins")
for f in failures:
    print("FAIL  " + f, file=sys.stderr)
if failures or savers == 0:
    sys.exit(1)
print(f"ok    {savers} cache-saving job(s) resolve the build plugins")
