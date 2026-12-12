# 24 drill: Chaos Mesh against the 08 services

Each experiment starts on fresh Inventory and Supplier pods. "held": the hypothesis held; "finding": the experiment
checks a weakness or a limit it found; "FAILED" and "unsupported" say why there are no numbers.

| Experiment | Fault | Outcome | Numbers |
|---|---|---|---|
| E1 | Supplier packets delayed 1.5 s (NetworkChaos) | held | spring median 2107 ms (fastest 990 ms); breakers answer at once from request r4j 3, sccb 6 |
| E2 | Supplier down (PodChaos pod-failure) | FAILED: E2 spring: median 300 ms; requests should pay their retries (>= 400 ms) | — |
| E3 | Supplier answers 503 (HTTPChaos) | held | Supplier calls for 12 requests: spring 36, r4j 9, sccb 9 |
| E4 | Redis killed (PodChaos pod-kill) | held | live while killed 24; cache writes lost 1, cache back after — s |
| E5 | Inventory CPU stress (StressChaos) | unsupported | — |
| E6 | Supplier name not resolved (DNSChaos) | finding | not injected: read-only-root-filesystem |
| E7 | Inventory clock 1 h behind (TimeChaos) | held | fetchedAt 3603 s behind; r4j breaker at once from request 3 |
| W | Slow Supplier → Redis killed → Supplier down (Workflow + StatusCheck) | finding | aborted by the status check after 41 s (breaker-open+cache-lost); failing check aborts after 22 s |
