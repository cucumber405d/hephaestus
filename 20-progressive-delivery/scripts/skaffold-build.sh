#!/usr/bin/env bash
# Skaffold custom build of Inventory (working directory: 19-service-mesh, Skaffold sets $IMAGE): 19's module with Jib
# straight to the local Docker daemon under the tag Skaffold chose.
set -euo pipefail
../mvnw -B -ntp -q -f pom.xml -pl inventory -am package jib:dockerBuild \
    -DskipTests -Dspotless.check.skip=true -Djib.to.image="$IMAGE"
