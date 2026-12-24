// What both duels share: fixed VUs, a warm-up that is not counted, one Trend per operation and one over all requests.
import exec from 'k6/execution';
import { Counter, Trend } from 'k6/metrics';

const OPS = ['equal', 'range', 'read', 'attribute', 'price',
  'exact', 'typo', 'word_form', 'compound', 'two_words', 'category'];
const trends = Object.fromEntries(OPS.map((op) => [op, new Trend(`op_${op}`)]));
const all = new Trend('op_all');
const failed = new Counter('failed');
const warmup = Number(__ENV.WARMUP || 15);

export const options = {
  vus: Number(__ENV.VUS || 4),
  duration: `${warmup + Number(__ENV.MEASURE || 30)}s`,
  summaryTrendStats: ['count', 'p(50)', 'p(95)'],
};

export const pick = (list) => list[Math.floor(Math.random() * list.length)];

export function measured(op, response) {
  const micros = Number(response.headers['X-Store-Time-Us']);
  if (response.status !== 200 || !(micros >= 0)) {
    failed.add(1);
    if (__ITER < 3) console.error(`${op}: ${response.status} ${response.body}`);
  } else if (exec.instance.currentTestRunDuration > warmup * 1000) {
    trends[op].add(micros);
    all.add(micros);
  }
  return response;
}

// One line of JSON on stdout: {"failed":0,"ops":{"all":{"count":..,"p50":..,"p95":..},..}}, microseconds
export function summary(data) {
  const ops = {};
  for (const [name, metric] of Object.entries(data.metrics)) {
    const v = metric.values;
    if (name.startsWith('op_') && v.count > 0) {
      ops[name.slice(3)] = { count: v.count, p50: v['p(50)'], p95: v['p(95)'] };
    }
  }
  const lost = data.metrics.failed ? data.metrics.failed.values.count : 0;
  return { stdout: `${JSON.stringify({ failed: lost, ops })}\n` };
}
