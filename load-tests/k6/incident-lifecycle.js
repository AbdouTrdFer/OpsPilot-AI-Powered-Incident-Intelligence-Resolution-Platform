import http from 'k6/http';
import { check, fail, sleep } from 'k6';
import { Trend } from 'k6/metrics';
import { signIn } from './session.js';

const BASE_URL = __ENV.BASE_URL || 'http://localhost:8080';
const lifecycleDuration = new Trend('incident_lifecycle_duration', true);

export const options = {
  scenarios: {
    incident_lifecycle: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '15s', target: 5 },
        { duration: '30s', target: 5 },
        { duration: '15s', target: 0 },
      ],
      gracefulRampDown: '5s',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<500'],
    incident_lifecycle_duration: ['p(95)<1500'],
  },
};

// Set by setup() and, from its result, by every virtual user.
let jsonHeaders;

export function setup() {
  waitForReadiness();
  jsonHeaders = signIn(BASE_URL);

  const response = http.post(
    `${BASE_URL}/api/v1/services`,
    JSON.stringify({
      name: `Load Test Service ${Date.now()}`,
      description: 'Created by the repeatable k6 load test',
    }),
    { headers: jsonHeaders },
  );

  if (!check(response, { 'service created': (result) => result.status === 201 })) {
    fail(`Unable to create load-test service: ${response.status} ${response.body}`);
  }

  return { serviceId: response.json('id'), headers: jsonHeaders };
}

export default function (data) {
  jsonHeaders = data.headers;
  const startedAt = Date.now();
  const incident = createIncident(data.serviceId);

  transitionIncident(incident.id, 'INVESTIGATING');
  transitionIncident(
    incident.id,
    'RESOLVED',
    'Validated and resolved by the load-test workflow',
  );

  const timeline = http.get(
    `${BASE_URL}/api/v1/incidents/${incident.id}/events`,
    { headers: jsonHeaders },
  );
  check(timeline, {
    'timeline returned': (response) => response.status === 200,
    'timeline has three events': (response) => response.json().length === 3,
  });

  lifecycleDuration.add(Date.now() - startedAt);
  sleep(0.2);
}

function createIncident(serviceId) {
  const response = http.post(
    `${BASE_URL}/api/v1/incidents`,
    JSON.stringify({
      serviceId,
      title: `Synthetic incident vu-${__VU}-iteration-${__ITER}`,
      description: 'Generated for controlled performance testing',
      severity: 'MEDIUM',
    }),
    { headers: jsonHeaders },
  );

  check(response, { 'incident created': (result) => result.status === 201 });
  return response.json();
}

function transitionIncident(incidentId, status, resolutionSummary = null) {
  const payload = { status };
  if (resolutionSummary) {
    payload.resolutionSummary = resolutionSummary;
  }

  const response = http.patch(
    `${BASE_URL}/api/v1/incidents/${incidentId}/status`,
    JSON.stringify(payload),
    { headers: jsonHeaders },
  );

  check(response, {
    [`incident transitioned to ${status}`]: (result) =>
      result.status === 200 && result.json('status') === status,
  });
}

function waitForReadiness() {
  const maxAttempts = 6;

  for (let attempt = 0; attempt < maxAttempts; attempt += 1) {
    const response = http.get(`${BASE_URL}/actuator/health/readiness`);
    if (response.status === 200 && response.json('status') === 'UP') {
      return;
    }

    sleep(Math.min(0.25 * (2 ** attempt), 4));
  }

  fail(`OpsPilot did not become ready at ${BASE_URL}`);
}
