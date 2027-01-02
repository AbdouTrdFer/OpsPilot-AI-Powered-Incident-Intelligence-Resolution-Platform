import { beforeEach, describe, expect, it, vi } from "vitest";

vi.mock("next/navigation", () => ({
  redirect: vi.fn((url: string) => {
    throw new Error(`NEXT_REDIRECT:${url}`);
  }),
}));
vi.mock("./api", async () => {
  class ApiError extends Error {
    constructor(readonly status: number) {
      super(String(status));
    }
  }
  return { ApiError, api: { me: vi.fn() } };
});

import { api, ApiError } from "./api";
import type { Role, User } from "./types";
import { allows, currentUser } from "./user";

const user = (role: Role): User => ({
  id: "u1",
  username: "ada",
  displayName: "Ada",
  role,
  enabled: true,
  createdAt: "2026-12-31T00:00:00Z",
});

beforeEach(() => vi.clearAllMocks());

describe("currentUser", () => {
  it("returns the signed-in user", async () => {
    vi.mocked(api.me).mockResolvedValue(user("VIEWER"));
    expect((await currentUser())?.username).toBe("ada");
  });

  it("sends the visitor to sign in when the session has ended", async () => {
    vi.mocked(api.me).mockRejectedValue(new ApiError(401, "Authentication required", undefined));
    await expect(currentUser()).rejects.toThrow("NEXT_REDIRECT:/login?ended=1");
  });

  it("does not sign anyone out because of an outage", async () => {
    vi.mocked(api.me).mockRejectedValue(new TypeError("fetch failed"));
    expect(await currentUser()).toBeNull();
    vi.mocked(api.me).mockRejectedValue(new ApiError(503, "Storage unavailable", undefined));
    expect(await currentUser()).toBeNull();
  });
});

describe("allows", () => {
  it("includes everything lower roles may do", () => {
    const roles: Role[] = ["VIEWER", "RESPONDER", "ADMIN"];
    const matrix = roles.map((actual) => roles.map((required) => allows(user(actual), required)));
    expect(matrix).toEqual([
      [true, false, false],
      [true, true, false],
      [true, true, true],
    ]);
  });

  it("offers everything while the role is unknown, because the API decides", () => {
    expect(allows(null, "ADMIN")).toBe(true);
  });
});
