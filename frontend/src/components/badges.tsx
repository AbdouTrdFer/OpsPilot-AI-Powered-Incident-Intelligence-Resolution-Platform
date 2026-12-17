import { humanize, severityStyles, statusStyles } from "@/lib/format";
import type { IncidentStatus, Severity } from "@/lib/types";

export function SeverityBadge({ severity }: { severity: Severity }) {
  return (
    <span className={`inline-flex rounded px-2 py-0.5 text-xs font-semibold ${severityStyles[severity]}`}>
      {severity}
    </span>
  );
}

export function StatusBadge({ status }: { status: IncidentStatus }) {
  return (
    <span className={`inline-flex rounded-full px-2 py-0.5 text-xs font-medium ring-1 ring-inset ${statusStyles[status]}`}>
      {humanize(status)}
    </span>
  );
}
