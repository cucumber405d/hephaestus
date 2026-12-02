| variant | ready ms, median (min–max) | Started in ms | memory after start MiB | memory after load MiB | req/s | p99 ms | failed requests % | image MiB | build s |
|---|---|---|---|---|---|---|---|---|---|
| jvm | exit:3 (1/5); 3975 (3900–4100) | 3375 (3300–3500) | 207 (205–210) | 320 | 1850 | 42.4 | 0.00 | 587 | 17 |
| native@128m | OOM (1/5); 188 (180–200) | 89 (85–95) | 60 (58–61) | 118 | 1400 | 30.0 | 1.25 ⚠ | 295 | 137 |

Memory: container memory as docker stats reports it (cgroup usage without inactive page cache), swap off.

Warm-up: requests per second in 5 s windows of the first minute under load

| variant | 0–5s | 5–10s |
|---|---|---|
| jvm | 400 | 1200 |
| native@128m | 1350 | 1390 |
