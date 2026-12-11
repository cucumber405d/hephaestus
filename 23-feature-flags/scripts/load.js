// Orders through the Spring Cloud Gateway inside the cluster at a constant rate, round robin over the customers
// c-0..c-<CUSTOMERS-1>, recording the X-Stock-Precheck each customer got. The order is for TONGS-01 (no stock), so
// every answer is a 409 and stock never changes. Env: BASE (http://gateway), RATE (orders/s, 20), DURATION (60s),
// CUSTOMERS (100). Prints the metrics as one "SUMMARY {json}" line; the per-customer counts are the submetrics
// precheck{customer:c-N,v:on|off|none}, which k6 reports only for thresholds, hence one no-op threshold per pair.
// "unexpected" counts answers other than the 409 (absent from the summary when there were none).
import http from 'k6/http';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://gateway';
const CUSTOMERS = Number(__ENV.CUSTOMERS || 100);
const precheck = new Counter('precheck');
const unexpected = new Counter('unexpected');

const thresholds = {};
for (let i = 0; i < CUSTOMERS; i++) {
  for (const v of ['on', 'off', 'none']) {
    thresholds[`precheck{customer:c-${i},v:${v}}`] = ['count>=0'];
  }
}

export const options = {
  scenarios: {
    orders: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.RATE || 20),
      timeUnit: '1s',
      duration: __ENV.DURATION || '60s',
      preAllocatedVUs: 40,
      maxVUs: 200,
    },
  },
  thresholds,
  summaryTrendStats: ['p(50)', 'p(95)', 'p(99)', 'max'],
};

const body = JSON.stringify({ lines: [{ sku: 'TONGS-01', quantity: 1 }] });

export default function () {
  const customer = `c-${exec.scenario.iterationInTest % CUSTOMERS}`;
  const res = http.post(`${BASE}/api/orders`, body, {
    headers: { 'Content-Type': 'application/json', 'X-Customer-Id': customer },
    timeout: '10s',
  });
  precheck.add(1, { customer, v: res.headers['X-Stock-Precheck'] || 'none' });
  if (res.status !== 409) {
    unexpected.add(1);
  }
}

export function handleSummary(data) {
  return { stdout: `SUMMARY ${JSON.stringify(data.metrics)}\n` };
}
