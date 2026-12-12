#!/usr/bin/env bash
# Which kinds of Chaos Mesh fault work on this cluster (kind on Docker Desktop's WSL2 kernel, or a CI runner)?
# Each kind is injected for a short time into throwaway pods (chaos/capability/) and its effect observed:
# a delay measured, a pod replaced, a 503 seen, a name not resolved, a clock an hour behind. A kind counts as
# supported only with an observed effect (StressChaos: injected, the load is not measured here).
# Writes chaos/capability.txt, read by scripts/chaos.sh. Needs the platform profile chaos, kubectl.
#   24-chaos-engineering/scripts/capability.sh
set -euo pipefail
cd "$(dirname "$0")/.."   # 24-chaos-engineering
NS=hephaestus-24
OUT=chaos/capability.txt
DIR=chaos/capability
k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
now() { date +%s; }

kubectl get crd networkchaos.chaos-mesh.org >/dev/null 2>&1 \
    || { echo "FAIL  Chaos Mesh is not installed (platform/bootstrap.sh chaos <branch>)" >&2; exit 1; }
kubectl -n chaos-mesh rollout status deploy/chaos-controller-manager --timeout=300s >/dev/null
kubectl -n chaos-mesh rollout status ds/chaos-daemon --timeout=300s >/dev/null

kubectl create namespace "$NS" --dry-run=client -o yaml | kubectl apply -f - >/dev/null
k apply -f "$DIR/targets.yaml" >/dev/null
k rollout status deploy/probe-target --timeout=180s >/dev/null
k wait --for=condition=Ready pod/probe-client pod/probe-clock --timeout=180s >/dev/null
cleanup() {
    k delete -f "$DIR" --ignore-not-found --wait=false >/dev/null 2>&1 || true
}
trap cleanup EXIT

client() { k exec probe-client -- "$@" 2>/dev/null | tr -d '\r'; }
# seconds a request from the client to the target takes (0 on failure)
took() { client curl -s -o /dev/null -m 10 -w '%{time_total}' http://probe-target || echo 0; }
status() { client curl -s -o /dev/null -m 10 -w '%{http_code}' http://probe-target || echo 000; }

: > "$OUT.tmp"
record() { printf '%-13s %-11s %s\n' "$1" "$2" "$3" | tee -a "$OUT.tmp"; }

# inject <file> <name> <kind-resource>: applies, waits for AllInjected; prints the reason when it never comes
inject() {
    k apply -f "$DIR/$1" >/dev/null
    if ! k wait --for=condition=AllInjected "$3/$2" --timeout=45s >/dev/null 2>&1; then
        k get "$3/$2" -o jsonpath='{.status.conditions}' | tr -d '\r' | cut -c1-200
        return 1
    fi
}
remove() { k delete -f "$DIR/$1" --ignore-not-found >/dev/null 2>&1 || true; sleep 3; }

# NetworkChaos: delay
if why=$(inject network-delay.yaml cap-delay networkchaos); then
    t=$(took)
    if awk -v t="$t" 'BEGIN { exit !(t >= 0.9) }'; then record NetworkChaos supported "delay seen: ${t}s"
    else record NetworkChaos unsupported "injected, but a request took ${t}s (netem missing in the kernel?)"; fi
else record NetworkChaos unsupported "not injected: $why"; fi
remove network-delay.yaml

# PodChaos: pod-kill
before=$(k get pod -l app.kubernetes.io/name=probe-target -o jsonpath='{.items[0].metadata.uid}' | tr -d '\r')
k apply -f "$DIR/pod-kill.yaml" >/dev/null
deadline=$(( $(now) + 45 )); after=$before
while [ "$after" = "$before" ] && [ "$(now)" -lt "$deadline" ]; do
    sleep 2
    after=$(k get pod -l app.kubernetes.io/name=probe-target -o jsonpath='{.items[0].metadata.uid}' 2>/dev/null | tr -d '\r')
done
if [ "$after" != "$before" ]; then record PodChaos supported "pod replaced"
else record PodChaos unsupported "the pod was not killed in 45 s"; fi
remove pod-kill.yaml
k rollout status deploy/probe-target --timeout=120s >/dev/null

# HTTPChaos: 503 instead of 200
if why=$(inject http-503.yaml cap-http503 httpchaos); then
    s=$(status)
    if [ "$s" = 503 ]; then record HTTPChaos supported "503 seen"
    else record HTTPChaos unsupported "injected, but the answer was $s"; fi
else record HTTPChaos unsupported "not injected: $why"; fi
remove http-503.yaml

# StressChaos: CPU
if why=$(inject stress-cpu.yaml cap-cpu stresschaos); then record StressChaos supported "injected (load not measured here)"
else record StressChaos unsupported "not injected: $why"; fi
remove stress-cpu.yaml

# DNSChaos: the client cannot resolve the target
if why=$(inject dns-error.yaml cap-dns dnschaos); then
    if client curl -s -o /dev/null -m 10 http://probe-target; then record DNSChaos unsupported "injected, but the name still resolved"
    else record DNSChaos supported "name not resolved"; fi
else record DNSChaos unsupported "not injected: $why"; fi
remove dns-error.yaml

# TimeChaos: the running clock process an hour behind the true time (a new process would not be affected)
if why=$(inject time-offset.yaml cap-time timechaos); then
    sleep 3
    c=$(k logs probe-clock --tail=1 | tr -d '\r'); t=$(k exec deploy/probe-target -- date +%s | tr -d '\r')
    d=$(( t - c ))
    if [ "$d" -ge 3500 ] && [ "$d" -le 3700 ]; then record TimeChaos supported "running process ${d}s behind"
    else record TimeChaos unsupported "injected, but the difference is ${d}s"; fi
else record TimeChaos unsupported "not injected: $why"; fi
remove time-offset.yaml

# Workflow: a one-step workflow finishes
k apply -f "$DIR/workflow.yaml" >/dev/null
if k wait --for=condition=Accomplished workflow/cap-workflow --timeout=60s >/dev/null 2>&1; then
    record Workflow supported "accomplished"
else record Workflow unsupported "not accomplished in 60 s"; fi
remove workflow.yaml

{
    echo "# Chaos Mesh fault kinds on this cluster ($(date -u +%Y-%m-%d), $(kubectl version -o json 2>/dev/null | grep -m1 gitVersion | tr -d ' ",' | cut -d: -f2), written by scripts/capability.sh)"
    cat "$OUT.tmp"
} > "$OUT"
rm -f "$OUT.tmp"
echo "CAPABILITY DONE: $OUT"
