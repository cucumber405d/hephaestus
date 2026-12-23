#!/usr/bin/env bash
# Proves that a pod of the kind cluster reaches the S3 storage that runs outside the cluster:
#   1. signed "s3 ls" of the backup bucket through the Service s3 succeeds,
#   2. the same request without a signature is refused (SeaweedFS without identities lets everybody in, and then
#      check 1 would be green with any keys).
#   29-backup-dr/scripts/test/s3-reachable.sh            (after scripts/s3-up.sh; needs kubectl)
set -euo pipefail

NS=hephaestus-29
POD=s3-reachable
ENDPOINT=http://s3.hephaestus-29.svc:8333
BUCKET=hephaestus-backups
AWS_CLI_IMAGE="${AWS_CLI_IMAGE:-amazon/aws-cli:2.44.7}"

k() { MSYS_NO_PATHCONV=1 kubectl -n "$NS" "$@"; }
fail() { echo "FAIL  $*" >&2; exit 1; }

# No cluster is an error of the environment, not a result of the test
kubectl get namespaces >/dev/null || { echo "ERROR the cluster does not answer, nothing was tested" >&2; exit 2; }
k get secret s3-credentials >/dev/null 2>&1 \
    || fail "Secret $NS/s3-credentials is missing (run scripts/s3-up.sh first)"

trap 'k delete pod "$POD" --ignore-not-found --wait=false >/dev/null 2>&1 || true' EXIT
k delete pod "$POD" --ignore-not-found >/dev/null
k apply -f - >/dev/null <<YAML
apiVersion: v1
kind: Pod
metadata:
  name: $POD
spec:
  restartPolicy: Never
  activeDeadlineSeconds: 240
  containers:
    - name: aws
      image: $AWS_CLI_IMAGE
      env:
        - name: AWS_ACCESS_KEY_ID
          valueFrom: {secretKeyRef: {name: s3-credentials, key: ACCESS_KEY_ID}}
        - name: AWS_SECRET_ACCESS_KEY
          valueFrom: {secretKeyRef: {name: s3-credentials, key: ACCESS_SECRET_KEY}}
        - {name: AWS_DEFAULT_REGION, value: us-east-1}
        - {name: AWS_ENDPOINT_URL, value: "$ENDPOINT"}
        - {name: AWS_MAX_ATTEMPTS, value: "2"}
      command:
        - /bin/sh
        - -c
        - |
          aws --cli-connect-timeout 10 --cli-read-timeout 20 s3 ls "s3://$BUCKET" || exit 1
          if aws --cli-connect-timeout 10 --cli-read-timeout 20 --no-sign-request s3 ls "s3://$BUCKET"; then
              echo "anonymous access is allowed"
              exit 1
          fi
          exit 0
YAML

phase=""
for _ in $(seq 1 130); do
    phase=$(k get pod "$POD" -o jsonpath='{.status.phase}')
    case "$phase" in Succeeded|Failed) break ;; esac
    sleep 2
done
if [ "$phase" != Succeeded ]; then
    k logs "$POD" >&2 || true
    k get events --field-selector "involvedObject.name=$POD" >&2 || true
    fail "a pod cannot use $ENDPOINT/$BUCKET (phase: ${phase:-none})"
fi
echo "ok s3 reachable from a pod"
