// 11: the Grafana dashboard of the order saga and one order as a trace (after e2e.sh and traffic.sh).
//   node saga.mjs <output directory>
import { camera } from "./lib.mjs";

const url = "http://localhost:3000";
const { page, shot, grafana, done } = await camera();
const get = await grafana(url);

await page.goto(`${url}/d/hephaestus-saga?from=now-4m&to=now&kiosk`);
await shot("saga-dashboard", "11-observability: the order saga under load, Grafana", 1250);

// One order that went through all four services
const uid = (await get("/api/datasources")).find((source) => source.type === "tempo").uid;
const now = Math.floor(Date.now() / 1000);
const query = encodeURIComponent('{ resource.service.name = "delivery" } && { resource.service.name = "payment" }');
const found = await get(`/api/datasources/proxy/uid/${uid}/api/search?q=${query}&start=${now - 200}&end=${now}&limit=50`);
if (!found.traces?.length) throw new Error("no trace through delivery and payment");
const longest = found.traces.toSorted((a, b) => b.durationMs - a.durationMs)[0].traceID.padStart(32, "0");
const tempo = { type: "tempo", uid };
const panes = { a: { datasource: uid, range: { from: "now-15m", to: "now" },
  queries: [{ refId: "A", datasource: tempo, queryType: "traceql", query: longest }] } };
await page.goto(`${url}/explore?schemaVersion=1&orgId=1&panes=${encodeURIComponent(JSON.stringify(panes))}`);
// The menu and the query editor say nothing about the order
await page.getByText("Service & Operation").waitFor({ timeout: 60_000 });
for (const name of ["Close menu", "Outline", "Collapse query row"]) {
  await page.getByRole("button", { name }).first().click({ timeout: 5000 }).catch(() => {});
}
await shot("saga-trace", "11-observability: one order through four services and Kafka, Tempo", 1400);
await done();
