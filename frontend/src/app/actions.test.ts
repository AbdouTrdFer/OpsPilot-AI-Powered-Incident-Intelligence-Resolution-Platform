import { beforeEach, describe, expect, it, vi } from "vitest";

// Server Actions are plain async functions; mock the framework and the API client around them.
vi.mock("next/cache", () => ({ refresh: vi.fn(), revalidatePath: vi.fn() }));
vi.mock("next/navigation", () => ({
  redirect: vi.fn((url: string) => {
    throw new Error(`NEXT_REDIRECT:${url}`);
  }),
}));
vi.mock("@/lib/api", async (importOriginal) => {
  const original = await importOriginal<typeof import("@/lib/api")>();
  return {
    ...original,
    api: {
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
import {
  addEvidenceAction,
  addNoteAction,
  createIncidentAction,
  registerServiceAction,
  runAnalysisAction,
  submitFeedbackAction,
  transitionIncidentAction,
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
