// Mixed load on the catalog: search with a filter, read by id with ETag (304 on a match), create with an
// Idempotency-Key. setup() seeds a category with 50 items for the reads and a second, empty one for the creates, so
// the searched set stays the same size however fast a variant creates items. Env: BASE, VUS (10), DURATION (60s).
import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE || 'http://catalog:8080';
export const options = {
  vus: Number(__ENV.VUS || 10),
  duration: __ENV.DURATION || '60s',
  summaryTrendStats: ['p(50)', 'p(95)', 'p(99)', 'max'],
};
const json = { headers: { 'Content-Type': 'application/json' } };

export function setup() {
  const category = http.post(`${BASE}/api/categories`, JSON.stringify({ name: `load-${Date.now()}` }), json).json();
  const items = [];
  for (let i = 0; i < 50; i++) {
    const body = { name: `anvil ${i}`, price: { amount: `${10 + i}.50`, currency: 'EUR' }, categoryId: category.id };
    const headers = { 'Content-Type': 'application/json', 'Idempotency-Key': `seed-${Date.now()}-${i}` };
    items.push(http.post(`${BASE}/api/items`, JSON.stringify(body), { headers }).json().id);
  }
  const sink = http.post(`${BASE}/api/categories`, JSON.stringify({ name: `sink-${Date.now()}` }), json).json();
  return { category: category.id, sink: sink.id, items };
}

export default function (data) {
  const roll = Math.random();
  if (roll < 0.5) {
    const res = http.get(`${BASE}/api/items?category=${data.category}&minPrice=20&size=20`);
    check(res, { 'search 200': (r) => r.status === 200 });
  } else if (roll < 0.9) {
    const id = data.items[Math.floor(Math.random() * data.items.length)];
    const first = http.get(`${BASE}/api/items/${id}`);
    const again = http.get(`${BASE}/api/items/${id}`, { headers: { 'If-None-Match': first.headers['Etag'] } });
    check(again, { 'etag 304': (r) => r.status === 304 });
  } else {
    const body = { name: 'hammer', price: { amount: '35.00', currency: 'EUR' }, categoryId: data.sink };
    const headers = { 'Content-Type': 'application/json', 'Idempotency-Key': `k-${__VU}-${__ITER}-${Date.now()}` };
    const res = http.post(`${BASE}/api/items`, JSON.stringify(body), { headers });
    check(res, { 'create 201': (r) => r.status === 201 });
  }
}

// In the cluster (scripts/scale-drill.sh runs k6 as a pod) the summary comes back on stdout as one JSON line;
// elsewhere the end-of-test summary is not needed (bench.sh and gc.sh export it with --summary-export).
export function handleSummary(data) {
  if (__ENV.SUMMARY_STDOUT) {
    return { stdout: `SUMMARY ${JSON.stringify(data.metrics)}\n` };
  }
  return { stdout: '' };
}
