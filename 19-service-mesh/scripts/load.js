// Orders through the Spring Cloud Gateway inside the cluster, at a constant rate (open model: a slow system does not
// slow the load down). One unit of BULK-01 per order, so stock never runs out. Env: BASE (http://gateway),
// RATE (orders/s, 20), DURATION (60s), SUMMARY_STDOUT (print the metrics as one "SUMMARY {json}" line).
import http from 'k6/http';
import { Counter, Rate } from 'k6/metrics';

const BASE = __ENV.BASE || 'http://gateway';
const ordersOk = new Counter('orders_ok');
const ordersFailed = new Rate('orders_failed');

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
  summaryTrendStats: ['p(50)', 'p(95)', 'p(99)', 'max'],
};

const body = JSON.stringify({ lines: [{ sku: 'BULK-01', quantity: 1 }] });
const params = { headers: { 'Content-Type': 'application/json' }, timeout: '10s' };

export default function () {
  const res = http.post(`${BASE}/api/orders`, body, params);
  const ok = res.status === 201;
  if (ok) {
    ordersOk.add(1);
  }
  ordersFailed.add(!ok);
}

export function handleSummary(data) {
  if (__ENV.SUMMARY_STDOUT) {
    return { stdout: `SUMMARY ${JSON.stringify(data.metrics)}\n` };
  }
  return { stdout: '' };
}
