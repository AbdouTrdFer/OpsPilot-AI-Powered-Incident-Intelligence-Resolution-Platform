import http from 'k6/http';
import { check, fail, sleep } from 'k6';
import { Trend } from 'k6/metrics';
import { signIn } from './session.js';

// Exercises the intelligence path: evidence capture, similar-incident search, runbook
// recommendations and analysis generation. Intended for the rule-based generator. Against a
// backend with a real LLM provider every iteration is a paid model call, so the scenario refuses
// to run unless ALLOW_LLM=true is set explicitly.

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const analysisDuration = new Trend('analysis_generation_duration', true);
const retrievalDuration = new Trend('retrieval_duration', true);

export const options = {
  scenarios: {
    incident_analysis: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '10s', target: 4 },
        { duration: '30s', target: 4 },
        { duration: '10s', target: 0 },
      ],
      gracefulRampDown: '5s',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    checks: ['rate>0.99'],
    retrieval_duration: ['p(95)<300'],
    analysis_generation_duration: ['p(95)<800'],
  },
};

// Set by setup() and, from its result, by every virtual user.
let jsonHeaders;

const HISTORY = [
  ['Checkout 5xx from database connection pool exhaustion', 'Rolled back release that halved maxPoolSize'],
  ['Search pods OOMKilled during reindex', 'Reduced reindex batch size and capped aggregations'],
  ['Payments timing out at upstream processor', 'Failed over to the secondary processor'],
];

export function setup() {
  waitForReadiness();
  jsonHeaders = signIn(BASE_URL);

  const status = http.get(`${BASE_URL}/api/v1/analysis/status`, { headers: jsonHeaders }).json();
  if (status.aiEnabled && __ENV.ALLOW_LLM !== 'true') {
    fail(`Provider ${status.provider} is enabled: every iteration would call the model. Set ALLOW_LLM=true to proceed.`);
  }

  const service = post('/api/v1/services', {
    name: `Analysis Load Test ${Date.now()}`,
    description: 'Created by the k6 analysis scenario',
  }, 201).json();

  post('/api/v1/runbooks', {
    serviceId: service.id,
    title: 'Database connection pool exhaustion',
    symptoms: 'HikariPool connection timeouts and 5xx on writes',
    steps: '1. Check pool metrics\n2. Roll back recent deploys',
    tags: ['database', 'connection-pool'],
  }, 201);

  for (const [title, resolution] of HISTORY) {
    const incident = post('/api/v1/incidents', { serviceId: service.id, title, severity: 'HIGH' }, 201).json();
    patch(`/api/v1/incidents/${incident.id}/status`, { status: 'INVESTIGATING' });
    patch(`/api/v1/incidents/${incident.id}/status`, { status: 'RESOLVED', resolutionSummary: resolution });
  }

  return { serviceId: service.id, provider: status.provider, headers: jsonHeaders };
}

export default function (data) {
  jsonHeaders = data.headers;
  const incident = post('/api/v1/incidents', {
    serviceId: data.serviceId,
    title: `Checkout connection timeouts vu-${__VU} iteration-${__ITER}`,
    description: 'Write requests failing after deploy',
    severity: 'HIGH',
  }, 201).json();

  post(`/api/v1/incidents/${incident.id}/evidence`, {
    type: 'LOG',
    source: 'k6',
    content: 'HikariPool-1 - Connection is not available, request timed out after 30000ms',
  }, 201);

  const retrievalStarted = Date.now();
  const similar = http.get(`${BASE_URL}/api/v1/incidents/${incident.id}/similar`, { headers: jsonHeaders });
  const runbooks = http.get(`${BASE_URL}/api/v1/incidents/${incident.id}/runbook-recommendations`, { headers: jsonHeaders });
  retrievalDuration.add(Date.now() - retrievalStarted);
  check(similar, { 'similar incidents found': (r) => r.status === 200 && r.json().length > 0 });
  check(runbooks, { 'runbook recommended': (r) => r.status === 200 && r.json().length > 0 });

  const analysis = http.post(`${BASE_URL}/api/v1/incidents/${incident.id}/analyses`, null, { headers: jsonHeaders });
  analysisDuration.add(analysis.timings.duration);
  check(analysis, {
    'analysis created': (r) => r.status === 201,
    'analysis has hypotheses': (r) => r.json('hypotheses').length > 0,
    'every hypothesis is cited': (r) => r.json('hypotheses').every((h) => h.citations.length > 0),
    'disclaimer present': (r) => typeof r.json('disclaimer') === 'string' && r.json('disclaimer').length > 0,
  });

  sleep(0.2);
}

function post(path, body, expectedStatus) {
  const response = http.post(`${BASE_URL}${path}`, JSON.stringify(body), { headers: jsonHeaders });
  if (!check(response, { [`POST ${path.split('/').slice(0, 4).join('/')} ${expectedStatus}`]: (r) => r.status === expectedStatus })) {
    fail(`POST ${path} -> ${response.status} ${response.body}`);
  }
  return response;
}

function patch(path, body) {
  const response = http.patch(`${BASE_URL}${path}`, JSON.stringify(body), { headers: jsonHeaders });
  if (response.status !== 200) {
    fail(`PATCH ${path} -> ${response.status} ${response.body}`);
  }
}

function waitForReadiness() {
  for (let attempt = 0; attempt < 6; attempt += 1) {
    const response = http.get(`${BASE_URL}/actuator/health/readiness`);
    if (response.status === 200 && response.json('status') === 'UP') {
      return;
    }
    sleep(Math.min(0.25 * (2 ** attempt), 4));
  }
  fail(`OpsPilot did not become ready at ${BASE_URL}`);
}
