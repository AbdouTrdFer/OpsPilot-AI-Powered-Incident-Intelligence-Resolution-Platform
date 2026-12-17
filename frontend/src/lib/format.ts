import type { IncidentStatus, Severity } from "./types";

export function formatDateTime(value: string | null | undefined): string {
  if (!value) {
    return "—";
  }
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) {
    return "—";
  }
  return `${date.toISOString().slice(0, 16).replace("T", " ")} UTC`;
}

export function confidencePercent(confidence: number): string {
  const clamped = Math.max(0, Math.min(1, confidence));
  return `${Math.round(clamped * 100)}%`;
}

/** The only forward transition the lifecycle allows, or null when the incident is resolved. */
export function nextStatus(status: IncidentStatus): IncidentStatus | null {
  switch (status) {
    case "OPEN":
      return "INVESTIGATING";
    case "INVESTIGATING":
      return "RESOLVED";
    default:
      return null;
  }
}

export const severityStyles: Record<Severity, string> = {
  LOW: "bg-slate-100 text-slate-700",
  MEDIUM: "bg-amber-100 text-amber-800",
  HIGH: "bg-orange-100 text-orange-800",
  CRITICAL: "bg-red-100 text-red-800",
};

export const statusStyles: Record<IncidentStatus, string> = {
  OPEN: "bg-red-50 text-red-700 ring-red-200",
  INVESTIGATING: "bg-blue-50 text-blue-700 ring-blue-200",
  RESOLVED: "bg-emerald-50 text-emerald-700 ring-emerald-200",
};

export function humanize(value: string): string {
  const lower = value.replaceAll("_", " ").toLowerCase();
  return lower.charAt(0).toUpperCase() + lower.slice(1);
}
