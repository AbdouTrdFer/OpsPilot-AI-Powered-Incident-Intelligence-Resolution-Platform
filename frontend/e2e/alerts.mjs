// End-to-end checks of the alert webhook: what a monitoring system sends, a responder sees.
//
//   node e2e/alerts.mjs [dashboardUrl] [apiUrl] [screenshotDir]
//
// Needs OPSPILOT_ADMIN_PASSWORD and OPSPILOT_WEBHOOK_TOKEN (environment or .env).
import { administrator, connect, request, setting } from "../../scripts/lib/api.mjs";
import { chromium, signIn } from "./lib/browser.mjs";

const baseUrl = (process.argv[2] ?? "http://localhost:3000").replace(/\/+$/, "");
const apiUrl = (process.argv[3] ?? process.env.OPSPILOT_API_URL ?? "http://localhost:8080").replace(/\/+$/, "");
const screenshotDir = process.argv[4];
const suffix = Date.now().toString(36);
const service = `alerts-${suffix}`;
const startsAt = new Date(Date.now() - 5 * 60_000).toISOString();

const alert = (name, severity, status = "firing", serviceName = service) => ({
  status,
  labels: { alertname: name, service: serviceName, severity },
  annotations: { summary: `${name} on ${serviceName}`, description: "HikariPool-1 - Connection is not available" },
  startsAt,
  endsAt: status === "resolved" ? new Date().toISOString() : "0001-01-01T00:00:00Z",
  fingerprint: `${name}-${suffix}`,
});
const send = async (alerts, token = setting("OPSPILOT_WEBHOOK_TOKEN")) =>
  (await request(apiUrl, "POST", "/api/v1/webhooks/alertmanager", { token, body: { groupKey: `group-${suffix}`, alerts } })).alerts;
const expectOutcomes = (results, ...expected) => {
  const actual = results.map((result) => result.outcome);
  if (actual.join() !== expected.join()) throw new Error(`expected ${expected}, got ${actual}`);
};

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1360, height: 1000 } });
const step = (name) => console.log(`✓ ${name}`);

try {
  const api = await connect(apiUrl);
  await api("POST", "/api/v1/services", { name: service });
  await signIn(page, baseUrl, administrator());

  const refused = await send([alert("DatabaseTimeouts", "critical")], "wrong-token").then(() => 200, (error) => error.status);
  if (refused !== 401) throw new Error(`a wrong token was answered with ${refused}`);
  step("the webhook refuses a wrong token (401)");

  expectOutcomes(await send([alert("DatabaseTimeouts", "critical"), alert("HighErrorRate", "warning")]), "INCIDENT_CREATED", "INCIDENT_CREATED");
  await page.goto(`${baseUrl}/incidents?status=OPEN`);
  await page.getByRole("link", { name: `DatabaseTimeouts: DatabaseTimeouts on ${service} (+1 more alert)` }).click();
  await page.getByRole("heading", { name: "Evidence (2)" }).waitFor();
  await page.getByText("Incident created").waitFor();
  await page.getByText("Created · alert-webhook").waitFor();
  step("two alerts of one group open one incident with both as evidence");

  expectOutcomes(await send([alert("DatabaseTimeouts", "critical"), alert("HighErrorRate", "warning")]), "DUPLICATE", "DUPLICATE");
  await page.reload();
  await page.getByRole("heading", { name: "Evidence (2)" }).waitFor();
  step("a repeated notification changes nothing");

  expectOutcomes(await send([alert("DatabaseTimeouts", "critical", "resolved")]), "EVIDENCE_ADDED");
  await page.reload();
  await page.getByRole("heading", { name: "Evidence (3)" }).waitFor();
  await page.getByText("RESOLVED DatabaseTimeouts").waitFor();
  await page.getByRole("button", { name: "Start investigating" }).waitFor();
  step("a resolved alert is recorded, and people still decide about the incident");

  await page.getByRole("button", { name: "Run analysis" }).click();
  await page.getByRole("heading", { name: "Hypotheses" }).waitFor();
  await page.locator("span.font-mono", { hasText: /^E\d$/ }).first().waitFor();
  if (screenshotDir) await page.screenshot({ path: `${screenshotDir}/alert-incident.png`, fullPage: true });
  step("analysis cites the alerts as evidence");

  expectOutcomes(await send([alert("Orphan", "critical", "firing", "never-registered")]), "UNKNOWN_SERVICE");
  step("alerts for unregistered services are reported, not lost silently");

  console.log("Alert checks passed.");
} catch (error) {
  await page.screenshot({ path: `${screenshotDir ?? "."}/alerts-failure.png`, fullPage: true }).catch(() => {});
  console.error(`✗ ${error.message}`);
  process.exitCode = 1;
} finally {
  await browser.close();
}
