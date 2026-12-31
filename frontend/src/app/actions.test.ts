import { beforeEach, describe, expect, it, vi } from "vitest";

// Server Actions are plain async functions; mock the framework and the API client around them.
vi.mock("next/cache", () => ({ refresh: vi.fn(), revalidatePath: vi.fn() }));
vi.mock("next/navigation", () => ({
  redirect: vi.fn((url: string) => {
    throw new Error(`NEXT_REDIRECT:${url}`);
  }),
}));
vi.mock("@/lib/session", async (importOriginal) => ({
  ...(await importOriginal<typeof import("@/lib/session")>()),
  startSession: vi.fn(),
  endSession: vi.fn(),
}));
vi.mock("@/lib/api", async (importOriginal) => {
  const original = await importOriginal<typeof import("@/lib/api")>();
  return {
    ...original,
    api: {
      login: vi.fn(),
      logout: vi.fn(),
      createUser: vi.fn(),
      updateUser: vi.fn(),
      createIncident: vi.fn(),
      transitionIncident: vi.fn(),
      addNote: vi.fn(),
      addEvidence: vi.fn(),
      runAnalysis: vi.fn(),
      submitFeedback: vi.fn(),
      createRunbook: vi.fn(),
      registerService: vi.fn(),
    },
  };
});

import { refresh, revalidatePath } from "next/cache";
import { redirect } from "next/navigation";
import { api, ApiError } from "@/lib/api";
import { endSession, startSession } from "@/lib/session";
import type { Login } from "@/lib/types";
import {
  addEvidenceAction,
  addNoteAction,
  createIncidentAction,
  createUserAction,
  registerServiceAction,
  runAnalysisAction,
  signInAction,
  signOutAction,
  submitFeedbackAction,
  transitionIncidentAction,
  updateUserAction,
} from "./actions";

const idle = { error: null };

function form(values: Record<string, string>): FormData {
  const data = new FormData();
  for (const [key, value] of Object.entries(values)) data.set(key, value);
  return data;
}

beforeEach(() => {
  vi.clearAllMocks();
});

describe("signing in and out", () => {
  const credentials = { username: " ada ", password: " spaces count " };

  it("stores the session and returns to the requested page", async () => {
    vi.mocked(api.login).mockResolvedValue({ token: "t1", expiresAt: "2027-01-01T08:00:00Z" } as Login);

    await expect(signInAction(idle, form({ ...credentials, next: "/runbooks" }))).rejects.toThrow("NEXT_REDIRECT:/runbooks");

    expect(api.login).toHaveBeenCalledWith({ username: "ada", password: " spaces count " });
    expect(startSession).toHaveBeenCalledWith("t1", "2027-01-01T08:00:00Z");
  });

  it("never redirects to another site", async () => {
    vi.mocked(api.login).mockResolvedValue({ token: "t1", expiresAt: "2027-01-01T08:00:00Z" } as Login);
    await expect(signInAction(idle, form({ ...credentials, next: "//evil.example" }))).rejects.toThrow("NEXT_REDIRECT:/incidents");
  });

  it("explains wrong credentials without starting a session", async () => {
    vi.mocked(api.login).mockRejectedValue(new ApiError(401, "Sign-in failed", "Invalid username or password"));
    expect(await signInAction(idle, form(credentials))).toEqual({ error: "Invalid username or password." });
    expect(await signInAction(idle, form({ username: "ada", password: "" }))).toEqual({ error: "Enter your username and password." });
    expect(startSession).not.toHaveBeenCalled();
  });

  it("signs out locally even when the API is unreachable", async () => {
    vi.mocked(api.logout).mockRejectedValue(new TypeError("fetch failed"));
    await expect(signOutAction()).rejects.toThrow("NEXT_REDIRECT:/login");
    expect(endSession).toHaveBeenCalled();
  });

  it("asks to sign in again when the session ended in the meantime", async () => {
    vi.mocked(api.addNote).mockRejectedValue(new ApiError(401, "Authentication required", undefined));
    await expect(addNoteAction("incident-1", idle, form({ note: "hello" }))).rejects.toThrow("NEXT_REDIRECT:/login?ended=1");
  });
});

describe("user administration", () => {
  it("creates users and leaves an empty password unchanged on update", async () => {
    await createUserAction(idle, form({ username: "ada", password: "long-enough-value", role: "VIEWER" }));
    expect(api.createUser).toHaveBeenCalledWith({ username: "ada", displayName: undefined, password: "long-enough-value", role: "VIEWER" });

    await updateUserAction("u1", idle, form({ role: "ADMIN", enabled: "false", password: "" }));
    expect(api.updateUser).toHaveBeenCalledWith("u1", { role: "ADMIN", enabled: false, password: undefined });
    expect(refresh).toHaveBeenCalledTimes(2);
  });

  it("rejects weak input before calling the API", async () => {
    expect((await createUserAction(idle, form({ username: "a b", password: "long-enough-value", role: "VIEWER" }))).error).toContain("username");
    expect((await createUserAction(idle, form({ username: "ada", password: "short", role: "VIEWER" }))).error).toContain("12 to 72");
    expect((await createUserAction(idle, form({ username: "ada", password: "long-enough-value", role: "OWNER" }))).error).toBe("Choose a role.");
    expect((await updateUserAction("u1", idle, form({ role: "ADMIN", enabled: "true", password: "short" }))).error).toContain("12 to 72");
    expect(api.createUser).not.toHaveBeenCalled();
    expect(api.updateUser).not.toHaveBeenCalled();
  });
});

describe("validation", () => {
  it("returns the parser error without calling the API or refreshing", async () => {
    const state = await addNoteAction("incident-1", idle, form({ note: "   " }));

    expect(state).toEqual({ error: "The note cannot be empty." });
    expect(api.addNote).not.toHaveBeenCalled();
    expect(refresh).not.toHaveBeenCalled();
  });

  it("requires a resolution summary before calling the API", async () => {
    const state = await transitionIncidentAction("incident-1", idle, form({ status: "RESOLVED" }));

    expect(state.error).toBe("Describe how the incident was resolved.");
    expect(api.transitionIncident).not.toHaveBeenCalled();
  });
});

describe("successful mutations", () => {
  it("sends the parsed body and refreshes the page", async () => {
    vi.mocked(api.addEvidence).mockResolvedValue({} as never);

    const state = await addEvidenceAction("incident-1", idle, form({ type: "LOG", source: " loki ", content: "OOMKilled" }));

    expect(state).toEqual({ error: null });
    expect(api.addEvidence).toHaveBeenCalledWith("incident-1", { type: "LOG", source: "loki", content: "OOMKilled" });
    expect(refresh).toHaveBeenCalledOnce();
  });

  it("runs an analysis for the bound incident", async () => {
    vi.mocked(api.runAnalysis).mockResolvedValue({} as never);

    expect(await runAnalysisAction("incident-9")).toEqual({ error: null });
    expect(api.runAnalysis).toHaveBeenCalledWith("incident-9");
    expect(refresh).toHaveBeenCalledOnce();
  });

  it("submits feedback for the bound analysis", async () => {
    vi.mocked(api.submitFeedback).mockResolvedValue({} as never);

    await submitFeedbackAction("analysis-3", idle, form({ verdict: "REJECTED", comment: "Wrong service" }));

    expect(api.submitFeedback).toHaveBeenCalledWith("analysis-3", { verdict: "REJECTED", comment: "Wrong service" });
  });

  it("creates an incident, revalidates the list and redirects to it", async () => {
    vi.mocked(api.createIncident).mockResolvedValue({ id: "new-id" } as never);

    await expect(
      createIncidentAction(idle, form({ serviceId: "s1", title: "Checkout down", severity: "HIGH" })),
    ).rejects.toThrow("NEXT_REDIRECT:/incidents/new-id");
    expect(revalidatePath).toHaveBeenCalledWith("/incidents");
    expect(redirect).toHaveBeenCalledWith("/incidents/new-id");
  });
});

describe("API failures", () => {
  it("surfaces the backend problem detail", async () => {
    vi.mocked(api.transitionIncident).mockRejectedValue(
      new ApiError(409, "Invalid incident transition", "Cannot transition incident from RESOLVED to INVESTIGATING"),
    );

    const state = await transitionIncidentAction("incident-1", idle, form({ status: "INVESTIGATING" }));

    expect(state.error).toBe("Invalid incident transition: Cannot transition incident from RESOLVED to INVESTIGATING");
    expect(refresh).not.toHaveBeenCalled();
  });

  it("hides network error details behind a generic message", async () => {
    vi.mocked(api.registerService).mockRejectedValue(new TypeError("fetch failed: ECONNREFUSED 10.0.0.12:8080"));

    const state = await registerServiceAction(idle, form({ name: "payments-api" }));

    expect(state.error).toBe("The OpsPilot API could not be reached. Try again in a moment.");
    expect(state.error).not.toContain("10.0.0.12");
  });

  it("does not redirect when incident creation fails", async () => {
    vi.mocked(api.createIncident).mockRejectedValue(new ApiError(404, "Monitored service not found", undefined));

    const state = await createIncidentAction(idle, form({ serviceId: "missing", title: "x", severity: "LOW" }));

    expect(state.error).toBe("Monitored service not found");
    expect(redirect).not.toHaveBeenCalled();
    expect(revalidatePath).not.toHaveBeenCalled();
  });
});
