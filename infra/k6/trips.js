import http from 'k6/http';
import { check, sleep } from 'k6';

// Lasttest für /api/v1/trips (auth via Keycloak password-grant).
//   k6 run infra/k6/trips.js -e API_BASE=http://localhost:8082
export const options = {
  stages: [
    { duration: '15s', target: 10 },
    { duration: '30s', target: 20 },
    { duration: '15s', target: 0 },
  ],
  thresholds: {
    http_req_duration: ['p(95)<500'],
    http_req_failed: ['rate<0.01'],
  },
};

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

export default (token) => {
  const res = http.get(`${BASE}/api/v1/trips`, {
    headers: { Authorization: `Bearer ${token}` },
  });
  check(res, { '200': (r) => r.status === 200 });
  sleep(0.2);
};
