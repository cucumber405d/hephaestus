// 12: the peak sale on the dashboard Scaling (peak.sh imports it).
//   node peak.mjs <output directory>        (after peak.sh; GRAFANA_URL, default http://grafana.localtest.me)
import { camera } from "./lib.mjs";

const url = process.env.GRAFANA_URL ?? "http://grafana.localtest.me";
const { page, shot, grafana, done } = await camera();
await grafana(url);
await page.goto(`${url}/d/hephaestus-scaling?from=now-${process.env.MINUTES ?? 25}m&to=now&kiosk`);
await shot("peak-scaling", "12-scaling-operations: a peak sale, KEDA adds pods and takes them away, Grafana", 1050);
await done();
