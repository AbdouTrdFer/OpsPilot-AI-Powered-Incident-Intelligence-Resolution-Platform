// Records a captioned product demo of the dashboard as a video.
//
//   node scripts/seed-demo.mjs                       # fresh backend with demo data first
//   node e2e/demo.mjs [dashboardUrl] [outputDir]     # writes <outputDir>/opspilot-demo.webm
//   ffmpeg -i <outputDir>/opspilot-demo.webm -c:v libx264 -crf 22 -pix_fmt yuv420p \
//     -movflags +faststart docs/demo/opspilot-demo.mp4
//
// The walkthrough drives the real dashboard against a real backend. Captions, a visible cursor
// and element highlights are injected into the page only for the recording. The narration is in
// docs/demo/README.md.
import { createRequire } from "node:module";
import { mkdirSync, renameSync } from "node:fs";
import path from "node:path";

const { chromium } = createRequire(import.meta.url)("playwright");

const baseUrl = (process.argv[2] ?? "http://localhost:3000").replace(/\/+$/, "");
const outputDir = path.resolve(process.argv[3] ?? "demo-output");
const size = { width: 1280, height: 720 };
const TOTAL_STEPS = 9;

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

async function settle() {
  await page.waitForLoadState("networkidle");
  await ensureOverlay();
}

// ---------------------------------------------------------------- walkthrough

try {
  await page.goto(`${baseUrl}/incidents`);
  await settle();
  await card(
    `<h1>OpsPilot</h1><div class="tag">From incident detection to intelligent resolution</div>
     <ul>
       <li>Track incidents, evidence and investigation notes</li>
       <li>Find similar past incidents and the right runbook</li>
       <li>Get AI root-cause hypotheses that cite their evidence</li>
       <li>Keep a human in control of every decision</li>
     </ul>
     <div class="small">Product walkthrough · about 2 minutes</div>`,
    6500,
  );

  // 1. Incident list
  await caption(1, "The incident list",
    "Every incident with its service, severity, status and detection time. The demo data holds two active incidents and five resolved ones that become knowledge for new incidents.", 2500);
  await highlight(page.locator("table"), 3500);
  await clearHighlight();
  await click(page.getByLabel("Status"));
  await page.getByLabel("Status").selectOption("INVESTIGATING");
  await click(page.getByRole("button", { name: "Filter" }));
  await settle();
  await caption(1, "Filter by service, status or severity",
    "Filters are plain links, so a filtered view can be shared with the team during an incident.", 3500);

  // 2. Incident detail
  await click(page.getByRole("link", { name: "Checkout errors: connection timeouts after deploy" }));
  await page.waitForURL(/\/incidents\/[0-9a-f-]{36}$/);
  await settle();
  await highlight(page.locator("header").filter({ hasText: "Checkout errors" }));
  await caption(2, "One page per incident",
    "Severity, status, affected service and timestamps, with the lifecycle action on the right. OpsPilot enforces OPEN → INVESTIGATING → RESOLVED.", 5000);

  // 3. Evidence and timeline
  const evidence = page.locator("section").filter({ has: page.getByRole("heading", { name: /^Evidence/ }) });
  await highlight(evidence);
  await caption(3, "Evidence: what responders observed",
    "Alerts, logs, metrics, traces, deploys and config changes are attached to the incident. Here: a 5xx alert, a HikariPool connection timeout and a deploy three minutes earlier.", 6000);
  await clearHighlight();
  const note = page.getByLabel("Investigation note");
  await note.scrollIntoViewIfNeeded();
  await caption(3, "Notes go on the audit timeline",
    "Every change (creation, status, evidence, notes, analyses, reviews) is recorded in order.", 1200);
  await type(note, "Rollback of release 2025.03 prepared, waiting for analysis");
  await click(page.getByRole("button", { name: "Add note" }));
  await page.getByText("Rollback of release 2025.03 prepared").first().waitFor();
  await highlight(page.locator("section").filter({ has: page.getByRole("heading", { name: "Timeline" }) }).locator("ol"), 3000);
  await clearHighlight();

  // 4. Related knowledge
  const related = page.locator("aside");
  await highlight(related.locator("section").nth(1));
  await caption(4, "Has this happened before?",
    "OpsPilot ranks resolved incidents by text similarity and shows how each one was fixed. Here it finds the earlier connection-pool outage and its rollback.", 5500);
  await highlight(related.locator("section").nth(2));
  await caption(4, "Which runbook applies?",
    "Runbooks for this service are ranked against the incident, so the right procedure is one click away.", 4500);
  await clearHighlight();

  // 5. AI analysis
  const analysis = page.locator("section").filter({ has: page.getByRole("heading", { name: "AI analysis" }) });
  await analysis.scrollIntoViewIfNeeded();
  await highlight(analysis.locator("p").first());
  await caption(5, "AI analysis",
    "With an Anthropic API key, OpsPilot asks Claude for root-cause hypotheses. This recording runs without a key, so the built-in rule-based engine answers; it is also the automatic fallback.", 6500);
  await clearHighlight();
  await click(page.getByRole("button", { name: "Run analysis" }));
  await page.getByRole("heading", { name: "Hypotheses" }).waitFor();
  await settle();
  await analysis.getByRole("heading", { name: "Hypotheses" }).scrollIntoViewIfNeeded();
  await highlight(analysis.locator("ol").first());
  await caption(5, "Hypotheses, ranked with confidence",
    "Each hypothesis explains its reasoning and cites its sources: E = evidence, N = note, I = similar incident, R = runbook. Claims without evidence get capped confidence and are flagged as uncited.", 7000);
  await clearHighlight();
  await pointAt(analysis.locator("span.font-mono").first());
  await caption(5, "Every claim is traceable",
    "Hover a citation to see the source it points to. Citations to sources that do not exist are removed before the result is shown.", 4500);

  // 6. Guardrails
  await highlight(analysis.getByRole("note"));
  await caption(6, "Built-in guardrails",
    "A disclaimer is always shown, risky actions are marked as needing human approval, and text inside logs is treated as data, so a log line cannot instruct the AI.", 6000);
  await clearHighlight();
  await click(analysis.getByText(/^Sources \(/));
  await highlight(analysis.locator("details"));
  await caption(6, "Fully auditable",
    "Each run records its sources, provider, model, prompt version, latency and token usage, for review and cost tracking.", 5000);
  await clearHighlight();

  // 7. Human review
  const verdict = analysis.getByLabel("Was this useful?");
  await verdict.scrollIntoViewIfNeeded();
  await caption(7, "The responder decides",
    "Engineers rate each analysis. Reviews go on the timeline and feed the quality metrics.", 1500);
  await click(verdict);
  await verdict.selectOption("ACCEPTED");
  await type(analysis.getByLabel("Comment"), "Pool size change in 2025.03 confirmed");
  await click(analysis.getByRole("button", { name: "Submit review" }));
  await analysis.getByText("Reviewed as").waitFor();
  await highlight(analysis.getByText("Reviewed as"), 2500);
  await clearHighlight();

  // 8. Resolve
  await page.evaluate(() => window.scrollTo({ top: 0, behavior: "smooth" }));
  await pause(800);
  await caption(8, "Resolve with a summary",
    "Resolving requires a summary of the fix. It becomes searchable knowledge that future analyses can cite.", 1500);
  // The seeded checkout incident is already INVESTIGATING, so the form asks for the summary.
  const summary = page.getByLabel("Resolution summary");
  await type(summary, "Rolled back release 2025.03 (pool size halved); added pool saturation alert");
  await click(page.getByRole("button", { name: "Resolve incident" }));
  await page.getByText("Resolution: ").waitFor();
  await settle();
  await highlight(page.getByText("Resolution: ").locator(".."), 3500);
  await clearHighlight();

  // 9. Knowledge base
  await click(page.getByRole("link", { name: "Runbooks" }));
  await page.waitForURL(/\/runbooks/);
  await settle();
  await caption(9, "Runbooks and services",
    "Teams maintain runbooks per service or across services, with tags. Everything shown here is also available through a documented REST API.", 5000);

  await card(
    `<h1>OpsPilot</h1><div class="tag">Evidence-grounded incident intelligence</div>
     <ul>
       <li>Spring Boot API · Next.js dashboard · Claude via the Anthropic Java SDK</li>
       <li>Every AI claim cites its evidence; humans approve every action</li>
       <li>Works offline with a deterministic fallback engine</li>
       <li>Tested: unit, integration, AI evaluation, browser end-to-end, load</li>
     </ul>
     <div class="small">Enable Claude: OPSPILOT_AI_PROVIDER=anthropic and ANTHROPIC_API_KEY · docs/review-guide.md</div>`,
    7000,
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
