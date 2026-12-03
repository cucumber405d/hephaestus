| scenario | metric | value | note |
|---|---|---|---|
| 1 good release | step 10 % | 128 s | from the template change |
| 1 good release | step 30 % | 262 s |  |
| 1 good release | step 60 % | 395 s |  |
| 1 good release | healthy | 401 s |  |
| 1 good release | inventory requests | 4012 |  |
| 1 good release | inventory 5xx | 0 |  |
| 1 good release | orders failed | 0.0 % | 5xx of Service ordering (active) over the release |
| 2 bad release | canary ready | 31 s | from the template change |
| 2 bad release | abort | 121 s | after the faults on the canary pods |
| 2 bad release | inventory requests | 1210 | canary window (faults -> abort) |
| 2 bad release | inventory 5xx | 36 |  |
| 2 bad release | inventory requests (all pods faulted) | 1198 | same faults on every pod for as long |
| 2 bad release | inventory 5xx (all pods faulted) | 361 |  |
| 2 bad release | error rate, canary | 3.0 % | computed |
| 2 bad release | error rate, all pods faulted | 30.1 % | computed |
| 2 bad release | blast radius (canary 5xx / all-pods 5xx) | 10.0 % | computed |
| 3 blue-green | preview analysis done | 22 s | from the template change |
| 3 blue-green | active switched | 58 s |  |
| 3 blue-green | orders failed | — | failed: Prometheus query failed |
| 4 budget burn | firing | 95 s | page alert at alert-sink after 30 % 503 on every pod |
| 4 budget burn | burn rate at firing | 59.8× | 5-minute window |
| 4 budget burn | resolved | 210 s | after the faults were reset |
