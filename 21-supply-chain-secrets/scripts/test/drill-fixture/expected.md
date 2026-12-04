| scenario | metric | value | note |
|---|---|---|---|
| 1 admission | signed and attested | admitted | 342 ms |
| 1 admission | unsigned | denied | supply-21-signed-images-key: image is not signed by a trusted signer of 21 |
| 1 admission | fixable CRITICAL | denied | supply-21-signed-images-key: report lists a CRITICAL |
| 1 admission | admission latency (signed) | 342 ms | server-side dry run |
| 2 secret rotation | Secret updated by External Secrets | 9 s | after the write to OpenBao |
| 2 secret rotation | Ordering restarted | 41 s |  |
| 2 secret rotation | availability requests | 250 | through the Gateway at 2/s |
| 2 secret rotation | failed requests | 0 |  |
| 2 secret rotation | failed share | 0.0 % |  |
| 3 certificate renewal | new certificate in the Secret | — | failed: no renewal in 120 s |
| 3 certificate renewal | Envoy serves the new certificate | 4 s | after the Secret changed |
