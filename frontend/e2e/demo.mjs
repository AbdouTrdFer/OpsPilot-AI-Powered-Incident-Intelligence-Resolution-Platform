// Records a captioned product demo of the dashboard as a video.
//
//   node scripts/seed-demo.mjs                               # freshly started stack, demo data first
//   node e2e/demo.mjs [dashboardUrl] [outputDir] [apiUrl]    # writes <outputDir>/opspilot-demo.webm
//
// The "Full stack" workflow records it against the Docker Compose stack and converts it to MP4.
// The walkthrough drives the real dashboard and sends a real alert to the webhook. Captions, a
// visible cursor, element highlights and the request panel are drawn into the page only for the
// recording. The narration is in docs/demo/README.md.
//
// Needs OPSPILOT_DEMO_PASSWORD and OPSPILOT_WEBHOOK_TOKEN (environment or .env).
import { mkdirSync, renameSync } from "node:fs";
import path from "node:path";

import { request, setting } from "../../scripts/lib/api.mjs";
import { sampleNotification } from "../../scripts/lib/sample-alert.mjs";
import { chromium } from "./lib/browser.mjs";

const baseUrl = (process.argv[2] ?? "http://localhost:3000").replace(/\/+$/, "");
const apiUrl = (process.argv[4] ?? process.env.OPSPILOT_API_URL ?? "http://localhost:8080").replace(/\/+$/, "");
const demoPassword = setting("OPSPILOT_DEMO_PASSWORD");
const webhookToken = setting("OPSPILOT_WEBHOOK_TOKEN");
if (!demoPassword || !webhookToken) throw new Error("Create .env first: node scripts/setup-env.mjs");
const outputDir = path.resolve(process.argv[3] ?? "demo-output");
const size = { width: 1280, height: 720 };
const TOTAL_STEPS = 10;

mkdirSync(outputDir, { recursive: true });
const browser = await chromium.launch();
const context = await browser.newContext({ viewport: size, recordVideo: { dir: outputDir, size } });
const page = await context.newPage();
const pause = (ms) => page.waitForTimeout(ms);

// ---------------------------------------------------------------- overlay helpers

async function ensureOverlay() {
  await page.evaluate(() => {
    if (document.getElementById("demo-caption")) return;
    const style = document.createElement("style");
    style.textContent = `
      #demo-caption { position: fixed; left: 24px; bottom: 24px; max-width: 760px; z-index: 2147483646;
        background: rgba(15, 23, 42, 0.92); color: #f8fafc; border-radius: 12px; padding: 14px 18px;
        font: 16px/1.45 system-ui, sans-serif; box-shadow: 0 10px 30px rgba(0,0,0,.25); transition: opacity .3s; }
      #demo-caption .step { color: #c4b5fd; font-size: 12px; font-weight: 600; letter-spacing: .06em; text-transform: uppercase; }
      #demo-caption .title { font-size: 19px; font-weight: 700; margin: 2px 0 4px; }
      #demo-cursor { position: fixed; left: 640px; top: 360px; width: 22px; height: 22px; margin: -11px 0 0 -11px;
        border-radius: 50%; background: rgba(124, 58, 237, .35); border: 2px solid #7c3aed; z-index: 2147483647;
        pointer-events: none; transition: left .7s ease, top .7s ease, transform .15s; }
      #demo-cursor.click { transform: scale(.6); }
      #demo-highlight { position: absolute; z-index: 2147483645; pointer-events: none; border: 3px solid #7c3aed;
        border-radius: 10px; box-shadow: 0 0 0 9999px rgba(15, 23, 42, .18); transition: all .4s ease; }
      #demo-card { position: fixed; inset: 0; z-index: 2147483647; display: flex; flex-direction: column;
        align-items: center; justify-content: center; text-align: center; background: #0f172a; color: #f8fafc;
        font: 20px/1.5 system-ui, sans-serif; padding: 60px; }
      #demo-card h1 { font-size: 52px; margin: 0 0 8px; letter-spacing: -.02em; }
      #demo-card .tag { color: #c4b5fd; font-size: 24px; margin-bottom: 28px; }
      #demo-card ul { text-align: left; margin: 0; padding: 0; list-style: none; }
      #demo-card li { margin: 6px 0; } #demo-card li::before { content: "▸ "; color: #a78bfa; }
      #demo-request { position: fixed; top: 84px; right: 24px; width: 640px; z-index: 2147483646; margin: 0;
        background: #0f172a; color: #e2e8f0; border-radius: 12px; padding: 16px 20px; white-space: pre-wrap;
        font: 13.5px/1.55 ui-monospace, Consolas, "Liberation Mono", monospace; box-shadow: 0 16px 40px rgba(0,0,0,.35); }
      #demo-request b { color: #c4b5fd; font-weight: 600; } #demo-request i { color: #86efac; font-style: normal; }
      #demo-card .small { color: #94a3b8; font-size: 15px; margin-top: 28px; }`;
    document.head.appendChild(style);
    const caption = document.createElement("div");
    caption.id = "demo-caption";
    caption.style.opacity = "0";
    const cursor = document.createElement("div");
    cursor.id = "demo-cursor";
    document.body.append(caption, cursor);
  });
}

async function caption(step, title, text, hold = 4200) {
  await ensureOverlay();
  await page.evaluate(
    ({ step, total, title, text }) => {
      const box = document.getElementById("demo-caption");
      box.innerHTML = `<div class="step">Step ${step} of ${total}</div><div class="title"></div><div class="text"></div>`;
      box.querySelector(".title").textContent = title;
      box.querySelector(".text").textContent = text;
      box.style.opacity = "1";
    },
    { step, total: TOTAL_STEPS, title, text },
  );
  await pause(hold);
}

const hideCaption = () =>
  page.evaluate(() => document.getElementById("demo-caption")?.style.setProperty("opacity", "0"));

// Scroll so the element sits near the top, leaving the bottom of the screen to the caption.
async function reveal(locator) {
  await locator.evaluate((el) => {
    const top = el.getBoundingClientRect().top + window.scrollY - 90;
    window.scrollTo({ top: Math.max(0, top), behavior: "smooth" });
  });
  await pause(700);
}

async function highlight(locator, hold = 0) {
  await reveal(locator);
  await ensureOverlay();
  const box = await locator.boundingBox();
  await page.evaluate((box) => {
    let el = document.getElementById("demo-highlight");
    if (!el) {
      el = document.createElement("div");
      el.id = "demo-highlight";
      document.body.appendChild(el);
    }
    Object.assign(el.style, {
      display: "block",
      left: `${box.x + window.scrollX - 8}px`,
      top: `${box.y + window.scrollY - 8}px`,
      width: `${box.width + 16}px`,
      height: `${box.height + 16}px`,
    });
  }, box);
  if (hold) await pause(hold);
}

async function clearHighlight() {
  await page.evaluate(() => document.getElementById("demo-highlight")?.style.setProperty("display", "none"));
}

async function pointAt(locator) {
  const visible = await locator.evaluate((el) => {
    const r = el.getBoundingClientRect();
    return r.top >= 60 && r.bottom <= window.innerHeight - 170;
  });
  if (!visible) await reveal(locator);
  await ensureOverlay();
  const box = await locator.boundingBox();
  const x = box.x + box.width / 2;
  const y = box.y + box.height / 2;
  await page.evaluate(({ x, y }) => {
    const cursor = document.getElementById("demo-cursor");
    cursor.style.left = `${x}px`;
    cursor.style.top = `${y}px`;
  }, { x, y });
  await page.mouse.move(x, y, { steps: 8 });
  await pause(800);
}

async function click(locator) {
  await pointAt(locator);
  await page.evaluate(() => document.getElementById("demo-cursor").classList.add("click"));
  await pause(150);
  await page.evaluate(() => document.getElementById("demo-cursor").classList.remove("click"));
  await locator.click();
}

async function type(locator, text) {
  await click(locator);
  await locator.pressSequentially(text, { delay: 28 });
  await pause(300);
}

async function card(html, hold) {
  await ensureOverlay();
  await page.evaluate((html) => {
    const el = document.createElement("div");
    el.id = "demo-card";
    el.innerHTML = html;
    document.body.appendChild(el);
  }, html);
  await pause(hold);
  await page.evaluate(() => document.getElementById("demo-card")?.remove());
}

/** Sends the alert to the webhook and shows the real request and answer next to the page. */
async function sendAlert(notification) {
  const [first, ...others] = notification.alerts;
  await ensureOverlay();
  await page.evaluate((body) => {
    document.getElementById("demo-request")?.remove();
    const panel = document.createElement("pre");
    panel.id = "demo-request";
    const heading = document.createElement("b");
    heading.textContent = "Alertmanager  →  POST /api/v1/webhooks/alertmanager\n";
    panel.append(heading, body);
    document.body.appendChild(panel);
  }, `Authorization: Bearer ••••••••••••\n\n${JSON.stringify(
    { status: first.status, labels: first.labels, annotations: first.annotations }, null, 2)}\n+ ${others.length} more alert (${others.map((alert) => alert.labels.alertname)})\n`);
  await pause(3500);
  const { alerts } = await request(apiUrl, "POST", "/api/v1/webhooks/alertmanager", { token: webhookToken, body: notification });
  await page.evaluate((lines) => {
    const answer = document.createElement("i");
    answer.textContent = `\n200 OK\n${lines.join("\n")}`;
    document.getElementById("demo-request").append(answer);
  }, alerts.map((alert, index) => `${notification.alerts[index].labels.alertname.padEnd(18)}${alert.outcome}`));
  return alerts;
}

const hideRequest = () => page.evaluate(() => document.getElementById("demo-request")?.remove());

async function settle() {
  await page.waitForLoadState("networkidle");
  await ensureOverlay();
}

// ---------------------------------------------------------------- walkthrough

const incidentTitle = /^UpstreamTimeouts: Card payments time out/;
const table = page.locator("table");
const section = (name) => page.locator("section").filter({ has: page.getByRole("heading", { name }) });

async function signInAs(username) {
  await type(page.getByLabel("Username"), username);
  await click(page.getByLabel("Password"));
  await page.getByLabel("Password").fill(demoPassword);
  await click(page.getByRole("button", { name: "Sign in" }));
  await page.getByRole("button", { name: "Sign out" }).waitFor();
  await settle();
}

try {
  await page.goto(`${baseUrl}/incidents`);
  await settle();
  await card(
    `<h1>OpsPilot</h1><div class="tag">From incident detection to intelligent resolution</div>
     <ul>
       <li>Alerts open incidents, without duplicates</li>
       <li>Similar past incidents and the right runbook are found for you</li>
       <li>AI root-cause hypotheses cite their evidence</li>
       <li>People stay in control of every decision</li>
     </ul>
     <div class="small">Product walkthrough · under 3 minutes</div>`,
    5500,
  );

  // 1. Sign in
  await caption(1, "Everyone signs in",
    "Viewers read, responders work on incidents, administrators manage services and users. The API enforces the roles, not just the screens.", 3500);
  await signInAs("responder");
  await highlight(table);
  await caption(1, "The incident list",
    "Rania is on call. The demo data holds two active incidents and five resolved ones, which are knowledge for new incidents.", 4500);
  await clearHighlight();

  // 2. Alert opens an incident
  const notification = sampleNotification({ startsAt: new Date(Date.now() - 4 * 60_000).toISOString() });
  await caption(2, "An alert arrives",
    "Monitoring calls an authenticated webhook. It understands Prometheus Alertmanager and Grafana, and its token works nowhere else.", 500);
  const opened = await sendAlert(notification);
  if (opened.some((alert) => alert.outcome !== "INCIDENT_CREATED")) throw new Error("the alert did not open a new incident; start from a fresh database");
  await pause(3000);
  await hideRequest();
  await page.reload();
  await settle();
  const incidentLink = page.getByRole("link", { name: incidentTitle });
  await highlight(page.getByRole("row").filter({ has: incidentLink }));
  await caption(2, "One incident for two related alerts",
    "The affected service, the severity and the title come from the alert labels.", 4000);
  await clearHighlight();

  // 3. Idempotency
  await caption(3, "Alerts repeat. Incidents don't.",
    "Monitoring systems send the same alert again and again, sometimes at the same moment. OpsPilot recognises every repeat.", 300);
  const repeated = await sendAlert(notification);
  if (repeated.some((alert) => alert.outcome !== "DUPLICATE")) throw new Error("the repeated alert was not recognised");
  await pause(3500);
  await hideRequest();
  await hideCaption();

  // 4. Incident page
  await click(incidentLink);
  await page.waitForURL(/\/incidents\/[0-9a-f-]{36}$/);
  await settle();
  await highlight(section(/^Evidence/));
  await caption(4, "The alerts are already attached as evidence",
    "Responders add logs, metrics, traces and deployments next to them.", 4500);
  await clearHighlight();
  await click(page.getByRole("button", { name: "Start investigating" }));
  await page.getByRole("button", { name: "Resolve incident" }).waitFor();
  const note = page.getByLabel("Investigation note");
  await reveal(section("Timeline"));
  await caption(4, "Rania takes the incident", "Notes capture what was checked, and become input for the analysis.", 800);
  await type(note, "Processor status page confirms degraded performance");
  await click(page.getByRole("button", { name: "Add note" }));
  await page.getByText("Processor status page confirms").first().waitFor();
  await highlight(section("Timeline").locator("ol"));
  await caption(4, "The timeline shows who did what",
    "The webhook opened the incident, Rania started the investigation and added a note. Entries are never changed or removed.", 5000);
  await clearHighlight();

  // 5. Related knowledge
  const related = page.locator("aside");
  await highlight(related.locator("section").nth(1));
  await caption(5, "Has this happened before?",
    "OpsPilot ranks resolved incidents by similarity and shows how each one was fixed. Here: a failover to the secondary processor.", 5000);
  await highlight(related.locator("section").nth(2));
  await caption(5, "Which runbook applies?",
    "Runbooks are ranked against the incident, so the right procedure is one click away.", 4000);
  await clearHighlight();

  // 6. AI analysis
  const analysis = section("AI analysis");
  await highlight(analysis);
  await caption(6, "AI analysis",
    "With an Anthropic API key, Claude proposes root causes. This recording runs without a key, so the built-in rule-based engine answers. It is also the automatic fallback.", 6000);
  await clearHighlight();
  await click(page.getByRole("button", { name: "Run analysis" }));
  await page.getByRole("heading", { name: "Hypotheses" }).waitFor();
  await settle();
  await highlight(analysis.locator("ol").first());
  await caption(6, "Ranked hypotheses with sources",
    "E is evidence, N a note, I a similar incident, R a runbook. Claims without a source get a low confidence, and invented sources are removed.", 7000);
  await clearHighlight();

  // 7. Guardrails
  await highlight(analysis.getByRole("note"));
  await caption(7, "Built-in guardrails",
    "Risky actions are marked as needing human approval, and text inside logs is treated as data, so a log line cannot instruct the AI.", 5500);
  await clearHighlight();
  await click(analysis.getByText(/^Sources \(/));
  await highlight(analysis.locator("details"));
  await caption(7, "Fully auditable",
    "Every run keeps its sources, model, prompt version, duration and token usage.", 4000);
  await clearHighlight();

  // 8. Human review
  const verdict = analysis.getByLabel("Was this useful?");
  await reveal(verdict);
  await caption(8, "The responder decides",
    "Engineers rate each analysis. Ratings go on the timeline and measure how useful the AI is.", 1200);
  await click(verdict);
  await verdict.selectOption("ACCEPTED");
  await type(analysis.getByLabel("Comment"), "Confirmed by the processor");
  await click(analysis.getByRole("button", { name: "Submit review" }));
  await analysis.getByText("Reviewed as").waitFor();
  await highlight(analysis.getByText("Reviewed as"), 2000);
  await clearHighlight();

  // 9. Resolve
  await page.evaluate(() => window.scrollTo({ top: 0, behavior: "smooth" }));
  await pause(800);
  await caption(9, "Resolve with a summary",
    "An alert that stops never closes an incident by itself. A person says what fixed it, and future analyses can cite that.", 2000);
  await type(page.getByLabel("Resolution summary"), "Failed over to the secondary processor");
  await click(page.getByRole("button", { name: "Resolve incident" }));
  await page.getByText("Resolution: ").waitFor();
  await settle();
  await highlight(page.getByText("Resolution: ").locator(".."), 3000);
  await clearHighlight();

  // 10. Roles
  await hideCaption();
  await click(page.getByRole("button", { name: "Sign out" }));
  await page.getByRole("heading", { name: "Sign in" }).waitFor();
  await settle();
  await caption(10, "What a viewer sees", "Victor may follow incidents, but not change them.", 300);
  await signInAs("viewer");
  await click(page.getByRole("link", { name: "Search latency spike with pod restarts" }));
  await page.waitForURL(/\/incidents\/[0-9a-f-]{36}$/);
  await settle();
  await highlight(page.getByText("Your role is read-only").locator(".."));
  await caption(10, "Read-only, everywhere",
    "Viewers see the whole incident without any actions. If they call the API directly, it answers 403.", 5000);
  await clearHighlight();

  await card(
    `<h1>OpsPilot</h1><div class="tag">Evidence-grounded incident intelligence</div>
     <ul>
       <li>Spring Boot · Next.js · Oracle AI Database · Claude</li>
       <li>Alerts in, one incident out, every change attributed</li>
       <li>Every AI claim cites its evidence, and people decide</li>
       <li>Tested on real Oracle, in the browser and under load</li>
     </ul>
     <div class="small">docker compose up  ·  or without Docker: node scripts/start-local.mjs</div>`,
    6000,
  );
} catch (error) {
  console.error(`✗ demo failed: ${error.message}`);
  await page.screenshot({ path: path.join(outputDir, "demo-failure.png") }).catch(() => {});
  process.exitCode = 1;
} finally {
  const video = page.video();
  await context.close();
  await browser.close();
  if (video && !process.exitCode) {
    const target = path.join(outputDir, "opspilot-demo.webm");
    renameSync(await video.path(), target);
    console.log(`Video written to ${target}`);
  }
}
