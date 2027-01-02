import { NextRequest } from "next/server";
import { describe, expect, it, vi } from "vitest";

vi.mock("next/headers", () => ({ cookies: vi.fn() }));

import { config, proxy } from "./proxy";

const visit = (path: string, cookie?: string) =>
  proxy(new NextRequest(`http://localhost:3000${path}`, { headers: cookie ? { cookie } : {} })).headers.get("location");

describe("proxy", () => {
  it("sends visitors without a session to sign in, remembering where they were going", () => {
    expect(visit("/incidents?status=OPEN")).toBe("http://localhost:3000/login?next=%2Fincidents%3Fstatus%3DOPEN");
    expect(visit("/")).toBe("http://localhost:3000/login");
  });

  it("lets everyone else through; the API validates the token", () => {
    expect(visit("/incidents", "opspilot_session=anything")).toBeNull();
  });

  it("never intercepts the sign-in page or static assets", () => {
    const matcher = new RegExp(`^${config.matcher[0]}$`);
    expect(matcher.test("/login")).toBe(false);
    expect(matcher.test("/_next/static/chunk.css")).toBe(false);
    expect(matcher.test("/incidents/123")).toBe(true);
    expect(matcher.test("/")).toBe(true);
  });
});
