import { describe, expect, it } from "vitest";
import {
  parseCreateIncident,
  parseEvidence,
  parseFeedback,
  parseNote,
  parseRunbook,
  parseService,
  parseTransition,
} from "./forms";

function form(values: Record<string, string>): FormData {
  const data = new FormData();
  for (const [key, value] of Object.entries(values)) data.set(key, value);
  return data;
}

describe("parseCreateIncident", () => {
  it("trims values and drops an empty description", () => {
    expect(parseCreateIncident(form({ serviceId: "s1", title: "  Checkout down ", description: " ", severity: "HIGH" })))
      .toEqual({ ok: true, value: { serviceId: "s1", title: "Checkout down", description: undefined, severity: "HIGH" } });
  });

  it("rejects an unknown severity and an over-long title", () => {
    expect(parseCreateIncident(form({ serviceId: "s1", title: "x", severity: "URGENT" })).ok).toBe(false);
    expect(parseCreateIncident(form({ serviceId: "s1", title: "x".repeat(151), severity: "LOW" }))).toEqual({
      ok: false,
      error: "The title must be at most 150 characters.",
    });
  });

  it("requires a service", () => {
    expect(parseCreateIncident(form({ title: "x", severity: "LOW" }))).toEqual({ ok: false, error: "Choose the affected service." });
  });
});

describe("parseTransition", () => {
  it("requires a resolution summary when resolving", () => {
    expect(parseTransition(form({ status: "RESOLVED" }))).toEqual({ ok: false, error: "Describe how the incident was resolved." });
    expect(parseTransition(form({ status: "RESOLVED", resolutionSummary: "Rolled back" }))).toEqual({
      ok: true,
      value: { status: "RESOLVED", resolutionSummary: "Rolled back" },
    });
  });

  it("does not require a summary to start investigating", () => {
    expect(parseTransition(form({ status: "INVESTIGATING" }))).toEqual({ ok: true, value: { status: "INVESTIGATING" } });
  });
});

describe("parseNote and parseEvidence", () => {
  it("rejects blank notes", () => {
    expect(parseNote(form({ note: "   " })).ok).toBe(false);
    expect(parseNote(form({ note: " Paged DB on-call " }))).toEqual({ ok: true, value: "Paged DB on-call" });
  });

  it("validates evidence type and content length", () => {
    expect(parseEvidence(form({ type: "PCAP", content: "x" })).ok).toBe(false);
    expect(parseEvidence(form({ type: "LOG", content: "x".repeat(4001) })).ok).toBe(false);
    expect(parseEvidence(form({ type: "LOG", source: "loki", content: "OOMKilled" }))).toEqual({
      ok: true,
      value: { type: "LOG", source: "loki", content: "OOMKilled" },
    });
  });
});

describe("parseFeedback", () => {
  it("accepts known verdicts only", () => {
    expect(parseFeedback(form({ verdict: "ACCEPTED" }))).toEqual({ ok: true, value: { verdict: "ACCEPTED" } });
    expect(parseFeedback(form({ verdict: "MAYBE" })).ok).toBe(false);
  });
});

describe("parseRunbook", () => {
  it("normalizes tags to lowercase and removes duplicates", () => {
    const result = parseRunbook(form({ title: "DB failover", steps: "1. Promote replica", tags: "Database, db ,DATABASE,," }));
    expect(result).toEqual({
      ok: true,
      value: { serviceId: undefined, title: "DB failover", symptoms: undefined, steps: "1. Promote replica", tags: ["database", "db"] },
    });
  });

  it("rejects over-long tags", () => {
    expect(parseRunbook(form({ title: "t", steps: "s", tags: "x".repeat(41) })).ok).toBe(false);
  });
});

describe("parseService", () => {
  it("requires a name within the backend limit", () => {
    expect(parseService(form({ name: "" })).ok).toBe(false);
    expect(parseService(form({ name: "x".repeat(101) })).ok).toBe(false);
    expect(parseService(form({ name: "payments-api" }))).toEqual({ ok: true, value: { name: "payments-api", description: undefined } });
  });
});
