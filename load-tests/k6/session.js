import http from 'k6/http';
import { fail } from 'k6';

/** Signs in once per test run and returns the headers for JSON requests. Call it from setup(). */
export function signIn(baseUrl) {
  const password = __ENV.OPSPILOT_ADMIN_PASSWORD;
  if (!password) {
    fail('Set OPSPILOT_ADMIN_PASSWORD to the administrator password of the target environment.');
  }
  const response = http.post(
    `${baseUrl}/api/v1/auth/login`,
    JSON.stringify({ username: __ENV.OPSPILOT_ADMIN_USERNAME || 'admin', password }),
    { headers: { Accept: 'application/json', 'Content-Type': 'application/json' } },
  );
  if (response.status !== 200) {
    fail(`Sign-in failed: ${response.status}`);
  }
  return {
    Accept: 'application/json',
    'Content-Type': 'application/json',
    Authorization: `Bearer ${response.json('token')}`,
  };
}
