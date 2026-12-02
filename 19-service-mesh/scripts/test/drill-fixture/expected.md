| scenario | app | mesh | faults | orders ok | errors | p99 | reached Inventory | mesh retries | ejections | v1 / v2 | status |
|---|---|---|---|---|---|---|---|---|---|---|---|
| 1 | none | plain | all 30% 503 | 812 | 29.6 % | 41.2 ms | 1154 | 0 | 0 | — | ok |
| 1 | r4j | plain | all 30% 503 | 1146 | 2.8 % | 355.9 ms | 1615 | 0 | 0 | — | ok |
| 1 | r4j | resilient | all 30% 503 | 1170 | 0.5 % | 402.2 ms | 2290 | 701 | 0 | — | ok |
| 2 | none | resilient+outlier | one v1 pod 100% 503 | 1199 | 0.0 % | 88.1 ms | 1260 | 40 | 2 | — | ok |
| 3 | none | plain | one v1 pod 3000 ms | — | — | — | — | — | — | — | failed: k6 pod did not start |
| 4 | none | plain | weights 90/10 -> 50/50 -> 0/100 | 1200 | 0.0 % | 30.0 ms | 1200 | 0 | 0 | v1 540 / v2 660 | ok |
