// Helpers shared by the browser scripts.
import { createRequire } from "node:module";

// require() so a globally installed Playwright (NODE_PATH) works as well as a local one.
export const { chromium } = createRequire(import.meta.url)("playwright");

export async function submitSignIn(page, { username, password }) {
  await page.getByLabel("Username").fill(username);
  await page.getByLabel("Password").fill(password);
  await page.getByRole("button", { name: "Sign in" }).click();
}

export async function signIn(page, baseUrl, credentials) {
  await page.goto(`${baseUrl}/login`);
  await submitSignIn(page, credentials);
  await page.getByRole("button", { name: "Sign out" }).waitFor();
}
