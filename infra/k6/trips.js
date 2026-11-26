import http from 'k6/http';
import { check, sleep } from 'k6';
import { uuidv4 } from 'https://jslib.k6.io/k6-utils/1.4.0/index.js';

// Lasttest: Lesen (Trip-Liste) und Schreiben (Reise anlegen, Packlisten-Eintrag mit Idempotency-Key,
// Wiederholung muss 409 + Idempotent-Replay liefern, Reise wieder löschen).
//   k6 run infra/k6/trips.js -e API_BASE=http://localhost:8082
// Gegen den kind-Cluster: -e API_BASE=http://localhost:8088 -e KC_TOKEN_URL=http://localhost:8088/auth/realms/vacation-planner/protocol/openid-connect/token
export const options = {
  scenarios: {
    read: { executor: 'ramping-vus', exec: 'read', startVUs: 0,
      stages: [{ duration: '15s', target: 10 }, { duration: '30s', target: 20 }, { duration: '15s', target: 0 }] },
    write: { executor: 'constant-vus', exec: 'write', vus: 3, duration: '60s' },
  },
  thresholds: {
    'http_req_duration{scenario:read}': ['p(95)<500'],
    'http_req_duration{scenario:write}': ['p(95)<800'],
    http_req_failed: ['rate<0.01'],
    checks: ['rate>0.99'],
  },
};

// Der erwartete 409 bei der Idempotenz-Wiederholung zählt nicht als Fehlschlag.
http.setResponseCallback(http.expectedStatuses({ min: 200, max: 399 }, 409));

const BASE = __ENV.API_BASE || 'http://localhost:8082';
const KC = __ENV.KC_TOKEN_URL || 'http://localhost:8090/realms/vacation-planner/protocol/openid-connect/token';

export function setup() {
  const r = http.post(KC, {
    grant_type: 'password',
    client_id: 'vacation-frontend',
    username: __ENV.KC_USER || 'testuser',
    password: __ENV.KC_PASS || 'test123',
  });
  if (r.status !== 200) {
    throw new Error('Token-Download fehlgeschlagen: ' + r.status);
  }
  return r.json('access_token');
}

const headers = (token, extra = {}) => ({
  headers: { Authorization: `Bearer ${token}`, 'Content-Type': 'application/json', ...extra },
});

export function read(token) {
  const res = http.get(`${BASE}/api/v1/trips`, headers(token));
  check(res, { 'Liste 200': (r) => r.status === 200 });
  sleep(0.2);
}

export function write(token) {
  const created = http.post(`${BASE}/api/v1/trips`, JSON.stringify({ title: `k6 ${uuidv4().slice(0, 8)}`, currency: 'EUR' }), headers(token));
  if (!check(created, { 'Trip angelegt (201)': (r) => r.status === 201 })) return;
  const id = created.json('id');

  const key = uuidv4();
  const body = JSON.stringify({ text: 'Zelt' });
  const first = http.post(`${BASE}/api/v1/trips/${id}/packing`, body, headers(token, { 'Idempotency-Key': key }));
  const replay = http.post(`${BASE}/api/v1/trips/${id}/packing`, body, headers(token, { 'Idempotency-Key': key }));
  check(first, { 'Eintrag angelegt (201)': (r) => r.status === 201 });
  check(replay, { 'Wiederholung wird erkannt (409)': (r) => r.status === 409 && r.headers['Idempotent-Replay'] === 'true' });
  const list = http.get(`${BASE}/api/v1/trips/${id}/packing`, headers(token));
  check(list, { 'genau ein Eintrag': (r) => r.json().length === 1 });

  http.del(`${BASE}/api/v1/trips/${id}`, null, headers(token));
  sleep(0.5);
}
