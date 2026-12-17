// End-to-end checks of the dashboard's unhappy paths against a running backend.
//
//   node e2e/edge-cases.mjs [dashboardUrl] [apiUrl] [offlineDashboardUrl]
//
// offlineDashboardUrl is optional: a second dashboard instance whose OPSPILOT_API_URL points at
// nothing, used to check the "API unreachable" experience during a backend outage.
//
// Covers: unknown and malformed incident ids, unknown routes, server-side validation of input that
// passes browser validation, and a stale page acting on an incident someone else already advanced
// (the backend's 409 problem detail must reach the user). Exits non-zero on the first failure.
import { createRequire } from "node:module";

const { chromium } = createRequire(import.meta.url)("playwright");

const baseUrl = (process.argv[2] ?? "http://localhost:3000").replace(/\/+$/, "");
const apiUrl = (process.argv[3] ?? process.env.OPSPILOT_API_URL ?? "http://localhost:8080").replace(/\/+$/, "");
const offlineUrl = process.argv[4]?.replace(/\/+$/, "");

async function api(method, path, body) {
  const response = await fetch(`${apiUrl}${path}`, {
    method,
    headers: { Accept: "application/json", ...(body ? { "Content-Type": "application/json" } : {}) },
    body: body ? JSON.stringify(body) : undefined,
  });
  if (!response.ok) throw new Error(`${method} ${path} -> ${response.status}`);
  return response.json();
}

const browser = await chromium.launch();
const page = await browser.newPage();
const step = (name) => console.log(`✓ ${name}`);

try {
  // Seed directly through the API: these checks are about the dashboard's error handling.
  const service = await api("POST", "/api/v1/services", { name: `edge-cases-${Date.now().toString(36)}` });
  const incident = await api("POST", "/api/v1/incidents", {
    serviceId: service.id,
    title: "Edge case incident",
    severity: "LOW",
  });

  let response = await page.goto(`${baseUrl}/incidents/00000000-0000-4000-8000-000000000000`);
  await page.getByRole("heading", { name: "Incident not found" }).waitFor();
  // The page streams, so the status line is sent before the lookup fails: HTTP 200 + not-found UI.
  step(`unknown incident id shows not-found (HTTP ${response.status()})`);

  await page.goto(`${baseUrl}/incidents/not-a-uuid`);
  await page.getByRole("heading", { name: "Incident not found" }).waitFor();
  step("malformed incident id shows not-found");

  response = await page.goto(`${baseUrl}/definitely/not/a/page`);
  await page.getByRole("heading", { name: "Page not found" }).waitFor();
  if (response.status() !== 404) throw new Error(`unknown route returned ${response.status()}`);
  step("unknown route returns 404 page");

  await page.goto(`${baseUrl}/incidents/${incident.id}`);
  await page.getByLabel("Investigation note").fill("    ");
  await page.getByRole("button", { name: "Add note" }).click();
  await page.getByRole("alert").filter({ hasText: "The note cannot be empty." }).waitFor();
  step("whitespace-only note is rejected inline");

  // Another responder advances the incident after this page was rendered.
  await api("PATCH", `/api/v1/incidents/${incident.id}/status`, { status: "INVESTIGATING" });
  await page.getByRole("button", { name: "Start investigating" }).click();
  await page.getByRole("alert").filter({ hasText: "Invalid incident status transition" }).waitFor();
  step("stale lifecycle action shows the backend conflict");

  await page.reload();
  await page.getByRole("button", { name: "Resolve incident" }).waitFor();
  step("reload shows the current lifecycle state");

  await page.goto(`${baseUrl}/incidents?status=EXPLODED&severity=NOPE`);
  await page.getByRole("navigation", { name: "Pagination" }).waitFor();
  // Next.js renders a hidden route announcer with role="alert"; only count our own notices.
  if (await page.locator('[role="alert"]:not(#__next-route-announcer__)').count()) {
    throw new Error("invalid filters produced an error notice");
  }
  if ((await page.getByLabel("Status").inputValue()) !== "") throw new Error("invalid status was not reset");
  step("invalid filter values are ignored");

  if (offlineUrl) {
    await page.goto(`${offlineUrl}/incidents`);
    await page.getByText("The OpsPilot API could not be reached").waitFor();
    await page.getByRole("link", { name: "New incident" }).waitFor();
    step("backend outage shows an explanation, navigation still works");

    await page.goto(`${offlineUrl}/services`);
    await page.getByLabel("Name").fill("during-outage");
    await page.getByRole("button", { name: "Register" }).click();
    await page.getByText("could not be reached. Try again in a moment.").last().waitFor();
    step("mutations during an outage fail with a generic message");
  } else {
    console.log("- skipped outage checks (no offlineDashboardUrl)");
  }

  console.log("Edge-case checks passed.");
} catch (error) {
  console.error(`✗ ${error.message}`);
  process.exitCode = 1;
} finally {
  await browser.close();
}
