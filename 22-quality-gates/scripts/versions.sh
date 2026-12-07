#!/usr/bin/env bash
# The latest releases on Maven Central of the tools 22 pins in the root POM (run once, when pinning or updating).
#   22-quality-gates/scripts/versions.sh
set -euo pipefail
latest() {   # latest <groupId> <artifactId>: <release> from maven-metadata.xml
    curl -fsS "https://repo1.maven.org/maven2/${1//.//}/$2/maven-metadata.xml" \
        | tr -d '\r' | sed -n 's:.*<release>\(.*\)</release>.*:\1:p'
}
for ga in com.google.errorprone:error_prone_core com.uber.nullaway:nullaway org.jspecify:jspecify \
        org.pitest:pitest-maven org.pitest:pitest-junit5-plugin org.sonarsource.scanner.maven:sonar-maven-plugin; do
    printf '%-60s %s\n' "$ga" "$(latest "${ga%%:*}" "${ga#*:}")"
done
