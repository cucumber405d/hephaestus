// 20: who answered during the releases, stable or canary, in Prometheus.
//   PROMETHEUS_URL=http://localhost:9090 node canary.mjs <output directory>       (after e2e.sh)
import { camera } from "./lib.mjs";

const url = process.env.PROMETHEUS_URL ?? "http://localhost:9090";
const { page, shot, done } = await camera();
const expression = process.env.EXPRESSION
  ?? `sum by (destination_service_name, response_code) (rate(istio_requests_total{reporter="waypoint",destination_service_namespace="hephaestus-20",destination_service_name=~"inventory.*"}[1m]))`;
const query = new URLSearchParams({ "g0.expr": expression, "g0.tab": "graph", "g0.range_input": process.env.RANGE ?? "45m" });
await page.goto(`${url}/query?${query}`);
await shot("canary-requests", "20-progressive-delivery: a good and a bad release, requests by version and answer, Prometheus", 900);
await done();
