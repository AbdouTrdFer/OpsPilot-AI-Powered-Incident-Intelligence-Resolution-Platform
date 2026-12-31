// End-to-end smoke test of the dashboard against a running backend.
//
//   OPSPILOT_API_URL=http://localhost:8080 npm run build && npm start   # dashboard on :3000
//   node e2e/smoke.mjs [baseUrl] [screenshotDir]
//
// Signs in as the administrator (OPSPILOT_ADMIN_PASSWORD, or .env) and drives the full responder
// flow in Chromium: register a service, write a runbook, resolve a past
// incident, declare a new one, attach evidence, add a note, run analysis, review it and resolve.
// Exits non-zero on the first failed step. Requires the `playwright` package and a Chromium build.
import { administrator } from "../../scripts/lib/api.mjs";
import { chromium, signIn } from "./lib/browser.mjs";

const baseUrl = (process.argv[2] ?? "http://localhost:3000").replace(/\/+$/, "");
const screenshotDir = process.argv[3];
const suffix = Date.now().toString(36);
const serviceName = `checkout-api-${suffix}`;
const pastTitle = `Checkout 5xx from database connection timeouts (${suffix})`;
const runbookTitle = `Database connection pool exhaustion (${suffix})`;
const currentTitle = `Checkout errors: database connection pool timeouts (${suffix})`;

const browser = await chromium.launch();
const page = await browser.newPage({ viewport: { width: 1360, height: 1000 } });
const step = (name) => console.log(`✓ ${name}`);

// A page can pass every functional check while its CSS or JS fails to load (for example, a server
// still running an older build). Record every failed static asset and fail the run on any.
const brokenAssets = [];
page.on("response", (response) => {
  if (response.url().includes("/_next/static/") && response.status() >= 400) {
    brokenAssets.push(`${response.status()} ${response.url()}`);
  }
});
const shot = async (name) => {
  if (screenshotDir) await page.screenshot({ path: `${screenshotDir}/${name}.png`, fullPage: true });
};

try {
  await signIn(page, baseUrl, administrator());
  step("sign in");

  await page.goto(`${baseUrl}/services`);
  await page.getByLabel("Name").fill(serviceName);
  await page.getByLabel("Description").fill("Customer checkout and payment orchestration");
  await page.getByRole("button", { name: "Register" }).click();
  await page.getByText(serviceName).first().waitFor();
  const styled = await page.evaluate(() => getComputedStyle(document.body).backgroundColor);
  if (styled === "rgba(0, 0, 0, 0)" || styled === "transparent") throw new Error("stylesheet not applied");
  step("register service");

  await page.goto(`${baseUrl}/runbooks`);
  await page.getByLabel("Service").selectOption({ label: serviceName });
  await page.getByLabel("Title").fill(runbookTitle);
  await page.getByLabel("Symptoms").fill("Timeouts acquiring database connections, 5xx spikes, pool saturation");
  await page.getByLabel("Steps").fill("1. Check pool metrics\n2. Roll back recent deploy\n3. Raise pool size temporarily");
  await page.getByLabel("Tags").fill("database, connection-pool");
  await page.getByRole("button", { name: "Create runbook" }).click();
  await page.getByRole("heading", { name: runbookTitle }).first().waitFor();
  step("create runbook");

  const declare = async (title, description, severity) => {
    await page.goto(`${baseUrl}/incidents/new`);
    await page.getByLabel("Service").selectOption({ label: serviceName });
    await page.getByLabel("Title").fill(title);
    await page.getByLabel("Severity").selectOption(severity);
    await page.getByLabel("Description").fill(description);
    await page.getByRole("button", { name: "Create incident" }).click();
    await page.waitForURL(/\/incidents\/[0-9a-f-]{36}$/);
    await page.getByRole("heading", { name: title }).waitFor();
  };

  await declare(pastTitle, "Connection pool exhausted after deploy", "HIGH");
  await page.getByRole("button", { name: "Start investigating" }).click();
  await page.getByRole("button", { name: "Resolve incident" }).waitFor();
  await page.getByLabel("Resolution summary").fill("Rolled back deploy 42 that halved the connection pool size");
  await page.getByRole("button", { name: "Resolve incident" }).click();
  await page.getByText("Resolution: ").waitFor();
  step("resolve historical incident");

  await declare(
    currentTitle,
    "Customers see 503 on checkout; connection timeouts in logs",
    "CRITICAL",
  );
  step("declare incident");

  await page.getByText("Add evidence").click();
  await page.getByLabel("Type").selectOption("LOG");
  await page.getByLabel("Source").fill("loki");
  await page.getByLabel("Content").fill("HikariPool-1 - Connection is not available, request timed out after 30000ms");
  await page.getByRole("button", { name: "Attach evidence" }).click();
  await page.getByText("HikariPool-1 - Connection is not available").first().waitFor();
  step("attach evidence");

  await page.getByLabel("Investigation note").fill("Pool usage at 100% since 10:02, matches deploy window");
  await page.getByRole("button", { name: "Add note" }).click();
  await page.getByText("Pool usage at 100% since 10:02").first().waitFor();
  step("add note");

  await page.getByRole("heading", { name: "Similar resolved incidents" }).waitFor();
  await page.getByRole("link", { name: pastTitle }).waitFor();
  await page.getByRole("link", { name: runbookTitle }).waitFor();
  step("similar incident and runbook recommendation shown");

  await page.getByRole("button", { name: "Run analysis" }).click();
  await page.getByRole("heading", { name: "Hypotheses" }).waitFor();
  await page.getByText("AI-assisted hypotheses for human validation", { exact: false }).first().waitFor();
  const citations = await page.locator("span.font-mono.text-\\[11px\\]").count();
  if (citations === 0) throw new Error("analysis rendered without citations");
  step(`run analysis (${citations} citation chips)`);
  await shot("incident-analysis");

  await page.getByLabel("Was this useful?").selectOption("PARTIALLY_HELPFUL");
  await page.getByLabel("Comment").fill("Right direction; pool size change confirmed");
  await page.getByRole("button", { name: "Submit review" }).click();
  await page.getByText("Reviewed as").waitFor();
  step("review analysis");

  await page.getByRole("button", { name: "Start investigating" }).click();
  await page.getByLabel("Resolution summary").fill("Restored pool size and added alert on pool saturation");
  await page.getByRole("button", { name: "Resolve incident" }).click();
  await page.getByText("This incident is resolved").waitFor();
  step("resolve incident");

  await page.goto(`${baseUrl}/incidents?status=RESOLVED`);
  await page.getByRole("link", { name: currentTitle }).waitFor();
  step("filter incident list");
  await shot("incidents");

  if (brokenAssets.length) throw new Error(`static assets failed to load:\n  ${brokenAssets.join("\n  ")}`);
  step("all static assets loaded");

  console.log("Smoke test passed.");
} catch (error) {
  await page.screenshot({ path: `${screenshotDir ?? "."}/smoke-failure.png`, fullPage: true }).catch(() => {});
  console.error(`✗ ${error.message}`);
  process.exitCode = 1;
} finally {
  await browser.close();
}
