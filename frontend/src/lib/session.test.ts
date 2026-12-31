import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";

const store = { get: vi.fn(), set: vi.fn(), delete: vi.fn() };
vi.mock("next/headers", () => ({ cookies: async () => store }));

import { endSession, safeReturnPath, SESSION_COOKIE, sessionToken, startSession } from "./session";

beforeEach(() => vi.clearAllMocks());
afterEach(() => vi.unstubAllEnvs());

describe("session cookie", () => {
  it("is unreadable for scripts, not sent cross-site, and expires with the session", async () => {
    await startSession("token-1", "2027-01-01T08:00:00Z");

    expect(store.set).toHaveBeenCalledWith(SESSION_COOKIE, "token-1", {
      httpOnly: true,
      sameSite: "lax",
      secure: true,
      path: "/",
      expires: new Date("2027-01-01T08:00:00Z"),
    });
  });

  it("only drops the secure flag when told to", async () => {
    vi.stubEnv("OPSPILOT_COOKIE_SECURE", "false");
    await startSession("token-1", "2027-01-01T08:00:00Z");
    expect(store.set.mock.calls[0][2].secure).toBe(false);
  });

  it("can be read and removed", async () => {
    store.get.mockReturnValue({ value: "token-1" });
    expect(await sessionToken()).toBe("token-1");
    await endSession();
    expect(store.delete).toHaveBeenCalledWith(SESSION_COOKIE);
  });
});

describe("safeReturnPath", () => {
  it("keeps paths inside the dashboard", () => {
    expect(safeReturnPath("/incidents?status=OPEN")).toBe("/incidents?status=OPEN");
    expect(safeReturnPath("/runbooks")).toBe("/runbooks");
  });

  it.each([
    undefined,
    "",
    "incidents",
    "https://evil.example/",
    "//evil.example",
    "/\\evil.example",
    "/\t/evil.example",
    "javascript:alert(1)",
    "/login?next=/login",
  ])("falls back to the incident list for %j", (value) => {
    expect(safeReturnPath(value)).toBe("/incidents");
  });
});
