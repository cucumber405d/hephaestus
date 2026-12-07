"""Modules with their own javac arguments or annotation processors must append them: a child's list replaces the
parent's element by element, so -Pquality would lose Error Prone (or the module its own processors).
    python3 pom_modules_check.py <module pom.xml>...
"""
import sys
import xml.etree.ElementTree as ET

M = "{http://maven.apache.org/POM/4.0.0}"
bad = []
for path in sys.argv[1:]:
    root = ET.parse(path).getroot()
    for tag in ("compilerArgs", "annotationProcessorPaths"):
        for e in root.iter(M + tag):
            if e.get("combine.children") != "append" and e.get("combine.self") != "override":
                bad.append(f"{path}: <{tag}> without combine.children=\"append\"")
for b in bad:
    print("FAIL  " + b, file=sys.stderr)
sys.exit(1 if bad else 0)
