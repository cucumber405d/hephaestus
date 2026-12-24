// The cards duel, one side per run: find by attribute and by range, read a card, change one attribute, change the
// price together with its history. The time is the store's own (X-Store-Time-Us), not HTTP. Every VU has cards of its
// own: the duel compares the stores, not lost races. Env: BASE, VUS, WARMUP and MEASURE in seconds.
import http from 'k6/http';
import { options as shared, measured, pick, summary } from './shared.js';

const ids = JSON.parse(open('/data/ids.json'));
export const options = shared;
export const handleSummary = summary;
const url = `${__ENV.BASE}/api/items`;
const between = (from, to) => from + Math.random() * (to - from);

const EQUAL = [
  ['WEAPONS', 'steel', ['Damast', '55Si7', 'C60', 'C45', 'X46Cr13']],
  ['ARMOR', 'steel', ['Damast', '55Si7', 'C60', 'C45', 'X46Cr13']],
  ['TOOLS', 'handleWood', ['Esche', 'Eiche', 'Hickory', 'Buche', 'Nussbaum']],
];
const RANGE = [
  ['WEAPONS', 'bladeLengthCm', 10, 135, 5],
  ['ARMOR', 'plates', 1, 115, 5],
  ['TOOLS', 'headWeightG', 100, 8500, 400],
];

function change(op, path, body) {
  const id = ids[Math.floor((Math.random() * ids.length) / options.vus) * options.vus + __VU - 1] || ids[__VU - 1];
  const card = measured('read', http.get(`${url}/${id}`, { tags: { name: 'read' } }));
  const headers = { 'Content-Type': 'application/json', 'If-Match': card.headers.Etag };
  measured(op, http.put(`${url}/${id}/${path}`, JSON.stringify(body), { headers, tags: { name: op } }));
}

export default function () {
  const roll = Math.random();
  if (roll < 0.3) {
    const [category, attribute, values] = pick(EQUAL);
    measured('equal', http.get(`${url}?category=${category}&attribute=${attribute}&eq=${pick(values)}`,
      { tags: { name: 'equal' } }));
  } else if (roll < 0.6) {
    const [category, attribute, low, high, width] = pick(RANGE);
    const from = Math.round(between(low, high));
    measured('range', http.get(`${url}?category=${category}&attribute=${attribute}&from=${from}&to=${from + width}`,
      { tags: { name: 'range' } }));
  } else if (roll < 0.8) {
    change('attribute', 'attributes/weightKg', { value: Math.round(between(200, 25000)) / 1000 });
  } else {
    change('price', 'price', { amount: between(5, 2500).toFixed(2), currency: 'EUR' });
  }
}
