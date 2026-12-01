## JFR: fixture

GC: 3 collections, pause p50 4.00 ms, max 10.50 ms, total 16.5 ms

| hot method (top frame) | samples | share |
|---|---|---|
| `org.postgresql.core.PGStream.receive` | 2 | 50% |
| `com.fasterxml.jackson.core.json.UTF8JsonGenerator.writeString` | 1 | 25% |
| `<no stack>` | 1 | 25% |

| allocated class | MiB (sampled weight) |
|---|---|
| `byte[]` | 4.0 |
| `java.lang.String` | 1.0 |
