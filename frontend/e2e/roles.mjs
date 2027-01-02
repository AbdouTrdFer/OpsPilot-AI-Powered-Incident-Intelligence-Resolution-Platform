// End-to-end checks of sign-in, roles and user administration against a running stack.
//
//   node e2e/roles.mjs [dashboardUrl] [apiUrl] [screenshotDir]
//
// Hiding a button is not access control, so every restriction is checked twice: the dashboard does
// not offer the action, and the API refuses it when called directly with that user's own token.
// Needs the administrator's credentials (OPSPILOT_ADMIN_PASSWORD or .env).
import { randomBytes } from "node:crypto";
import { administrator, connect, request } from "../../scripts/lib/api.mjs";
import { chromium, signIn, submitSignIn } from "./lib/browser.mjs";

const baseUrl = (process.argv[2] ?? "http://localhost:3000").replace(/\/+$/, "");
const apiUrl = (process.argv[3] ?? process.env.OPSPILOT_API_URL ?? "http://localhost:8080").replace(/\/+$/, "");
const screenshotDir = process.argv[4];
const suffix = Date.now().toString(36);
const viewer = { username: `viewer-${suffix}`, password: randomBytes(12).toString("hex") };
const responder = { username: `responder-${suffix}`, password: randomBytes(12).toString("hex") };

const browser = await chromium.launch();
const step = (name) => console.log(`✓ ${name}`);
const expect = (condition, message) => {
  if (!condition) throw new Error(message);
};
const newPage = async () => (await browser.newContext({ viewport: { width: 1360, height: 1000 } })).newPage();
const tokenOf = async (page) => (await page.context().cookies()).find((cookie) => cookie.name === "opspilot_session");
const statusOf = (method, path, token, body) =>
  request(apiUrl, method, path, { token, body }).then(() => 200, (error) => error.status);
const admin = await newPage();
let current = admin;

try {
  await admin.goto(`${baseUrl}/incidents?status=OPEN`);
  await admin.getByRole("heading", { name: "Sign in" }).waitFor();
  step("visitors are asked to sign in");

  await submitSignIn(admin, { ...administrator(), password: "wrong password" });
  await admin.getByRole("alert").filter({ hasText: "Invalid username or password." }).waitFor();
  expect(!(await tokenOf(admin)), "a session was created for a wrong password");
  if (screenshotDir) await admin.screenshot({ path: `${screenshotDir}/sign-in.png` });
  step("a wrong password is rejected");

  await submitSignIn(admin, administrator());
  await admin.waitForURL(`${baseUrl}/incidents?status=OPEN`);
  const cookie = await tokenOf(admin);
  expect(cookie.httpOnly && cookie.secure && cookie.sameSite === "Lax", "session cookie is not protected");
  expect(!(await admin.evaluate(() => document.cookie)).includes("opspilot_session"), "scripts can read the session");
  step("sign-in returns to the requested page with a protected cookie");

  await admin.getByRole("link", { name: "Users" }).click();
  // Next.js keeps the page you came from mounted but hidden, so look inside this form only.
  const form = admin.locator("aside").filter({ hasText: "Add a user" });
  for (const [user, role] of [[viewer, "VIEWER"], [responder, "RESPONDER"]]) {
    await form.getByLabel("Username").fill(user.username);
    await form.getByLabel("Initial password").fill(user.password);
    await form.getByLabel("Role").selectOption(role);
    await form.getByRole("button", { name: "Create user" }).click();
    await admin.getByRole("listitem", { name: user.username }).waitFor();
  }
  if (screenshotDir) await admin.screenshot({ path: `${screenshotDir}/users.png`, fullPage: true });
  step("the administrator creates a viewer and a responder");

  const asAdmin = await connect(apiUrl);
  const service = await asAdmin("POST", "/api/v1/services", { name: `roles-${suffix}` });
  const incident = await asAdmin("POST", "/api/v1/incidents", { serviceId: service.id, title: "Role check", severity: "LOW" });

  const viewerPage = (current = await newPage());
  await signIn(viewerPage, baseUrl, viewer);
  await viewerPage.goto(`${baseUrl}/incidents/${incident.id}`);
  await viewerPage.getByText("Your role is read-only").waitFor();
  await viewerPage.getByRole("heading", { name: "AI analysis" }).waitFor();
  for (const name of ["Add note", "Attach evidence", "Run analysis", "Start investigating"]) {
    expect((await viewerPage.getByRole("button", { name }).count()) === 0, `viewer is offered "${name}"`);
  }
  if (screenshotDir) await viewerPage.screenshot({ path: `${screenshotDir}/viewer-incident.png`, fullPage: true });
  await viewerPage.goto(`${baseUrl}/users`);
  await viewerPage.getByText("Only administrators can manage users.").waitFor();
  expect((await viewerPage.getByRole("link", { name: "Users" }).count()) === 0, "viewer is offered user administration");
  step("a viewer reads everything and is offered no changes");

  const viewerToken = (await tokenOf(viewerPage)).value;
  expect((await statusOf("GET", `/api/v1/incidents/${incident.id}`, viewerToken)) === 200, "viewer cannot read");
  expect((await statusOf("POST", `/api/v1/incidents/${incident.id}/notes`, viewerToken, { note: "no" })) === 403, "viewer can write");
  expect((await statusOf("GET", "/api/v1/users", viewerToken)) === 403, "viewer can list users");
  step("the API refuses the viewer's direct calls (403)");

  const responderPage = (current = await newPage());
  await signIn(responderPage, baseUrl, responder);
  await responderPage.goto(`${baseUrl}/incidents/${incident.id}`);
  await responderPage.getByLabel("Investigation note").fill("Checked by the responder");
  await responderPage.getByRole("button", { name: "Add note" }).click();
  await responderPage.getByRole("listitem").filter({ hasText: "Checked by the responder" }).getByText(responder.username).waitFor();
  await responderPage.goto(`${baseUrl}/services`);
  await responderPage.getByText(`roles-${suffix}`).waitFor();
  expect((await responderPage.getByRole("button", { name: "Register" }).count()) === 0, "responder can register services");
  step("a responder works on the incident, and the timeline names them");

  current = admin;
  await admin.reload();
  const entry = admin.getByRole("listitem", { name: responder.username });
  await entry.getByText("Change access").click();
  await entry.getByLabel("Access").selectOption("false");
  await entry.getByRole("button", { name: "Save" }).click();
  await entry.getByText("Disabled", { exact: true }).first().waitFor();
  current = responderPage;
  await responderPage.goto(`${baseUrl}/incidents`);
  await responderPage.getByText("Your session has ended").waitFor();
  await submitSignIn(responderPage, responder);
  await responderPage.getByRole("alert").filter({ hasText: "Invalid username or password." }).waitFor();
  step("disabling a user ends their session and blocks sign-in");

  current = viewerPage;
  await viewerPage.getByRole("button", { name: "Sign out" }).click();
  await viewerPage.getByRole("heading", { name: "Sign in" }).waitFor();
  expect((await statusOf("GET", "/api/v1/incidents", viewerToken)) === 401, "the token still works after signing out");
  await viewerPage.goto(`${baseUrl}/incidents`);
  await viewerPage.getByRole("heading", { name: "Sign in" }).waitFor();
  step("signing out revokes the session on the server");

  console.log("Role checks passed.");
} catch (error) {
  await current.screenshot({ path: `${screenshotDir ?? "."}/roles-failure.png`, fullPage: true }).catch(() => {});
  console.error(`✗ ${error.message}`);
  process.exitCode = 1;
} finally {
  await browser.close();
}
