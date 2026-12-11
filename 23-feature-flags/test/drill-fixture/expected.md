# 23 drill: flagd provider in-process vs RPC

Orders through the Gateway at 20/s from k6, 100 customers, stock precheck at 50 %. "down": flagd stopped before the
run. Unexpected answers: anything but the 409 of the out-of-stock order.

| Provider | flagd | p50 | p99 | Unexpected answers | Customers in precheck |
|---|---|---|---|---|---|
| in-process | up | 8.4 ms | 31.1 ms | 0 | 49 % |
| in-process | down | 7.9 ms | 28.5 ms | 0 | 49 % |
| rpc | up | 11.3 ms | 45.7 ms | 0 | 49 % |
| rpc | down | 9.0 ms | 512.8 ms | 3 | 0 % |
