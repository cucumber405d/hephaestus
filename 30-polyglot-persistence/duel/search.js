// The search duel, one side per run: the labelled queries in random order, every answer with facets and twenty hits.
// Env: BASE, SEARCH_PATH (/api/items/search or /api/search), VUS, WARMUP and MEASURE in seconds.
import http from 'k6/http';
import { options as shared, measured, pick, summary } from './shared.js';

const { queries } = JSON.parse(open('/duel/queries.json'));
export const options = shared;
export const handleSummary = summary;

export default function () {
  const query = pick(queries);
  const category = query.category ? `&category=${query.category}` : '';
  const op = query.kind.replace(' ', '_');
  measured(op, http.get(`${__ENV.BASE}${__ENV.SEARCH_PATH}?q=${encodeURIComponent(query.q)}${category}`,
    { tags: { name: op } }));
}
