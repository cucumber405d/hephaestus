| variant | ready ms, median (min–max) | Started in ms | RSS after start MiB | RSS after load MiB | req/s | p99 ms | image MiB | build s |
|---|---|---|---|---|---|---|---|---|
| jvm | 4000 (3900–4300) | 3400 (3300–3600) | 208 (205–212) | 320 | 1850 | 42.4 | 587 | 17 |
| native@128m | OOM (1/5), 188 (180–200) | 89 (85–95) | 60 (58–61) | 118 | 1400 | 30.0 | 295 | 137 |

Warm-up: requests per second in 5 s windows of the first minute under load

| variant | 0–5s | 5–10s |
|---|---|---|
| jvm | 400 | 1200 |
| native@128m | 1350 | 1390 |
