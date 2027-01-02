// A small signed-in API client shared by the demo, seed and end-to-end scripts. No dependencies.
import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";

const envFile = fileURLToPath(new URL("../../.env", import.meta.url));

/** Reads a setting from the environment, or else from the .env file in the repository root. */
export function setting(name, fallback) {
  if (process.env[name]) return process.env[name];
  const stored = existsSync(envFile) && readFileSync(envFile, "utf8").match(new RegExp(`^${name}=(.*)$`, "m"))?.[1].trim();
  return stored || fallback;
}

export function administrator() {
  const password = setting("OPSPILOT_ADMIN_PASSWORD");
  if (!password) throw new Error("Set OPSPILOT_ADMIN_PASSWORD, or create .env with: node scripts/setup-env.mjs");
  return { username: setting("OPSPILOT_ADMIN_USERNAME", "admin"), password };
}

/** Sends one request and returns the parsed body; throws an error with a `status` on failure. */
export async function request(apiUrl, method, path, { body, token, headers } = {}) {
  const response = await fetch(`${apiUrl}${path}`, {
    method,
    headers: {
      Accept: "application/json",
      ...(body ? { "Content-Type": "application/json" } : {}),
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...headers,
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await response.text();
  if (!response.ok) {
    throw Object.assign(new Error(`${method} ${path} -> ${response.status} ${text}`), { status: response.status });
  }
  return text ? JSON.parse(text) : undefined;
}

/** Signs in and returns call(method, path, body), acting as that user (the administrator by default). */
export async function connect(apiUrl, credentials = administrator()) {
  const { token } = await request(apiUrl, "POST", "/api/v1/auth/login", { body: credentials });
  return (method, path, body) => request(apiUrl, method, path, { body, token });
}
