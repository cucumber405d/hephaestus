#!/usr/bin/env bash
# Starts the Docker daemon inside the dev container (as root, on every start) and waits until it answers.
set -euo pipefail
if docker info >/dev/null 2>&1; then exit 0; fi
# the PID file survives a stopped container and would stop the next daemon
rm -f /var/run/docker.pid /var/run/docker/containerd/containerd.pid
# "dind" prepares cgroups and mounts for a nested daemon, as in the official image
nohup dind dockerd --group docker > /var/log/dockerd.log 2>&1 &
for _ in $(seq 1 60); do
    if docker info >/dev/null 2>&1; then echo "ok    Docker $(docker version --format '{{.Server.Version}}')"; exit 0; fi
    sleep 1
done
tail -20 /var/log/dockerd.log >&2
echo "FAIL  the Docker daemon did not start" >&2
exit 1
