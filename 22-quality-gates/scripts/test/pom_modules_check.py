"""Modules with their own javac arguments or annotation processors must append them: a child's list replaces the
parent's element by element, so -Pquality would lose Error Prone (or the module its own processors). Warns about
annotation processors that a module only has as a dependency: the profile's explicit annotationProcessorPaths turn
off javac's discovery on the classpath, so under -Pquality they would silently not run.
    python3 pom_modules_check.py <module pom.xml>...
"""
import sys
import xml.etree.ElementTree as ET

M = "{http://maven.apache.org/POM/4.0.0}"
PROCESSORS = {"lombok", "spring-boot-configuration-processor", "hibernate-jpamodelgen", "mapstruct-processor"}
bad = []
for path in sys.argv[1:]:
    root = ET.parse(path).getroot()
    for d in root.findall(f"{M}dependencies/{M}dependency"):
        artifact = (d.findtext(f"{M}artifactId") or "").strip()
        if artifact in PROCESSORS:
            print(f"WARN  {path}: annotation processor {artifact} as a dependency - not run under -Pquality; "
                  "declare it in annotationProcessorPaths (combine.children=\"append\")", file=sys.stderr)
    for tag in ("compilerArgs", "annotationProcessorPaths"):
        for e in root.iter(M + tag):
            if e.get("combine.children") != "append" and e.get("combine.self") != "override":
                bad.append(f"{path}: <{tag}> without combine.children=\"append\"")
for b in bad:
    print("FAIL  " + b, file=sys.stderr)
sys.exit(1 if bad else 0)
