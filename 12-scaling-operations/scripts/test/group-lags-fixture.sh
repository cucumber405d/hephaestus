#!/usr/bin/env bash
# Self-test of group_lags (lib.sh): the lag per consumer group of the saga from kafka-consumer-groups.sh --describe,
# in a fixed order, with Windows line endings (written here, not stored: .gitattributes normalizes files to LF),
# partitions without a committed offset ("-") and foreign groups.
#   bash 12-scaling-operations/scripts/test/group-lags-fixture.sh
set -uo pipefail
HERE="$(cd "$(dirname "$0")" && pwd)"
# shellcheck source=../lib.sh
. "$HERE/../lib.sh"
sample() {
    printf '%s\r\n' "" \
        "GROUP           TOPIC              PARTITION  CURRENT-OFFSET  LOG-END-OFFSET  LAG             CONSUMER-ID     HOST            CLIENT-ID" \
        "delivery        delivery.commands  0          120             130             10              c1              /10.0.0.1       client-1" \
        "delivery        delivery.commands  1          50              53              3               c1              /10.0.0.1       client-1" \
        "payment         payment.commands   0          7               7               0               c2              /10.0.0.2       client-2" \
        "ordering        ordering.replies   2          -               40              -               -               -               -" \
        "ordering        ordering.replies   3          10              15              5               c3              /10.0.0.3       client-3" \
        "connect-cluster connect-offsets    0          1               9               8               c9              /10.0.0.9       client-9"
}
want="delivery_lag=13 inventory_lag=0 ordering_lag=5 payment_lag=0"
got=$(sample | group_lags)
if [ "$got" = "$want" ]; then
    echo "ok    group lags: $got"
else
    echo "FAIL  group lags: got '$got', want '$want'"
    exit 1
fi
