#!/usr/bin/env bash
# Static check of the root POM's profile "quality" (no Maven needed): Error Prone + NullAway appended to javac and to
# the modules' annotation processors, generated sources excluded, NullAway off for test sources, PIT bound with the
# JUnit 5 platform plugin and a threshold property - and nothing of it outside the profile.
#   22-quality-gates/scripts/test/pom-check.sh
set -euo pipefail
cd "$(dirname "$0")/../../.."   # repository root
python3 - pom.xml <<'PY'
import sys, xml.etree.ElementTree as ET
N = {"m": "http://maven.apache.org/POM/4.0.0"}
root = ET.parse(sys.argv[1]).getroot()
text = lambda e: (e.text or "").strip() if e is not None else ""
def plugin(parent, artifact):
    for p in parent.findall("m:plugins/m:plugin", N):
        if text(p.find("m:artifactId", N)) == artifact:
            return p
    return None
build = root.find("m:build", N)
assert plugin(build, "maven-compiler-plugin") is None or "ErrorProne" not in ET.tostring(plugin(build, "maven-compiler-plugin"), encoding="unicode"), \
    "Error Prone outside the profile: the default build would change"
assert plugin(build, "pitest-maven") is None, "PIT outside the profile"
profile = next((p for p in root.findall("m:profiles/m:profile", N) if text(p.find("m:id", N)) == "quality"), None)
assert profile is not None, "no profile quality"
props = {e.tag.split("}")[1]: text(e) for e in root.find("m:properties", N)}
for v in ("error-prone.version", "nullaway.version", "jspecify.version", "pitest.version", "pitest-junit5.version", "sonar-maven-plugin.version"):
    assert props.get(v), f"property {v} not pinned"
pprops = {e.tag.split("}")[1]: text(e) for e in profile.find("m:properties", N)}
assert pprops.get("quality.nullaway.level") == "WARN" and pprops.get("quality.pit.threshold") == "0", pprops
assert "-XepAllErrorsAsWarnings" in pprops.get("quality.errorprone.args", ""), "warn mode is not the default"
pbuild = profile.find("m:build", N)
compiler = plugin(pbuild, "maven-compiler-plugin")
assert compiler is not None, "no compiler plugin in the profile"
conf = compiler.find("m:configuration", N)
apt = conf.find("m:annotationProcessorPaths", N)
assert apt is not None and apt.get("combine.children") == "append", "annotation processors not appended (MapStruct etc. would be lost)"
assert {text(p.find("m:artifactId", N)) for p in apt.findall("m:path", N)} >= {"error_prone_core", "nullaway"}, "Error Prone/NullAway missing"
args = conf.find("m:compilerArgs", N)
assert args is not None and args.get("combine.children") == "append", "compiler args not appended"
a = [text(x) for x in args.findall("m:arg", N)]
assert "-XDcompilePolicy=simple" in a and "--should-stop=ifError=FLOW" in a, a
xplugin = next((x for x in a if x.startswith("-Xplugin:ErrorProne")), "")
for opt in ("-XepExcludedPaths:.*/target/generated-sources/.*", "-Xep:NullAway:${quality.nullaway.level}",
            "-XepOpt:NullAway:AnnotatedPackages=de.ibikus.appa.hephaestus", "${quality.errorprone.args}"):
    assert opt in xplugin, f"-Xplugin:ErrorProne without {opt}"
assert text(conf.find("m:fork", N)) == "true" and any(x.startswith("-J--add-exports=jdk.compiler/") for x in a), \
    "javac must fork with the jdk.compiler exports Error Prone needs (JDK 25)"
test = next((e for e in compiler.findall("m:executions/m:execution", N) if text(e.find("m:id", N)) == "default-testCompile"), None)
assert test is not None, "no default-testCompile execution"
targs = [text(x) for x in test.findall("m:configuration/m:compilerArgs/m:arg", N)]
tx = next((x for x in targs if x.startswith("-Xplugin:ErrorProne")), "")
assert "-Xep:NullAway:OFF" in tx, "NullAway not off for test sources"
pit = plugin(pbuild, "pitest-maven")
assert pit is not None, "no PIT in the profile"
pc = pit.find("m:configuration", N)
assert text(pc.find("m:mutationThreshold", N)) == "${quality.pit.threshold}", "PIT threshold not a property"
assert "*IT" in [text(x) for x in pc.findall("m:excludedTestClasses/m:param", N)], "PIT runs *IT"
assert any(text(d.find("m:artifactId", N)) == "pitest-junit5-plugin" for d in pit.findall("m:dependencies/m:dependency", N)), "no pitest-junit5-plugin"
deps = [text(d.find("m:artifactId", N)) for d in profile.findall("m:dependencies/m:dependency", N)]
assert "jspecify" in deps, "JSpecify annotations not available in the profile"
print("root POM: profile quality OK")
PY
# modules with their own javac arguments or processors append them (scripts/test/pom_modules_check.py)
git ls-files '*/pom.xml' | grep -v '^pom.xml$' | tr '\n' '\0' | xargs -0 python3 22-quality-gates/scripts/test/pom_modules_check.py
echo "pom check OK"
