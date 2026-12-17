import { describe, expect, it } from "vitest";
import { confidencePercent, formatDateTime, humanize, nextStatus } from "./format";

describe("format helpers", () => {
  it("formats ISO timestamps in UTC", () => {
    expect(formatDateTime("2026-12-01T10:05:42.123Z")).toBe("2026-12-01 10:05 UTC");
    expect(formatDateTime(null)).toBe("—");
    expect(formatDateTime("not a date")).toBe("—");
  });

  it("renders clamped confidence percentages", () => {
    expect(confidencePercent(0.724)).toBe("72%");
    expect(confidencePercent(1.7)).toBe("100%");
    expect(confidencePercent(-1)).toBe("0%");
  });

  it("follows the incident lifecycle", () => {
    expect(nextStatus("OPEN")).toBe("INVESTIGATING");
    expect(nextStatus("INVESTIGATING")).toBe("RESOLVED");
    expect(nextStatus("RESOLVED")).toBeNull();
  });

  it("humanizes enum values", () => {
    expect(humanize("CONFIG_CHANGE")).toBe("Config change");
    expect(humanize("PARTIALLY_HELPFUL")).toBe("Partially helpful");
  });
});
