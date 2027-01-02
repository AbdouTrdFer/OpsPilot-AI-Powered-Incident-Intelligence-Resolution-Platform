import type { Metadata } from "next";
import Link from "next/link";
import { Suspense } from "react";
import { Allowed } from "@/components/allowed";
import { ApiErrorNotice } from "@/components/api-error";
import { SeverityBadge, StatusBadge } from "@/components/badges";
import { Skeleton } from "@/components/skeleton";
import { api, type IncidentQuery } from "@/lib/api";
import { formatDateTime, humanize } from "@/lib/format";
import { SEVERITIES, STATUSES, type Severity, type IncidentStatus } from "@/lib/types";

export const metadata: Metadata = { title: "Incidents" };

const PAGE_SIZE = 20;

export default function IncidentsPage(props: PageProps<"/incidents">) {
  return (
    <section className="space-y-6">
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-semibold tracking-tight">Incidents</h1>
        <Suspense fallback={null}>
          <Allowed role="RESPONDER">
            <Link
              href="/incidents/new"
              className="rounded-md bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-700"
            >
              New incident
            </Link>
          </Allowed>
        </Suspense>
      </div>
      <Suspense fallback={<Skeleton label="Loading incidents…" />}>
        <IncidentList searchParams={props.searchParams} />
      </Suspense>
    </section>
  );
}

function single(value: string | string[] | undefined): string | undefined {
  return Array.isArray(value) ? value[0] : value || undefined;
}

async function IncidentList({ searchParams }: { searchParams: Promise<Record<string, string | string[] | undefined>> }) {
  const params = await searchParams;
  const query: IncidentQuery = {
    page: Math.max(0, Number(single(params.page) ?? 0) || 0),
    size: PAGE_SIZE,
    serviceId: single(params.serviceId),
    status: STATUSES.includes(single(params.status) as IncidentStatus) ? (single(params.status) as IncidentStatus) : undefined,
    severity: SEVERITIES.includes(single(params.severity) as Severity) ? (single(params.severity) as Severity) : undefined,
  };

  let services, page;
  try {
    [services, page] = await Promise.all([api.listServices(), api.listIncidents(query)]);
  } catch (error) {
    return <ApiErrorNotice error={error} />;
  }
  const serviceNames = new Map(services.map((service) => [service.id, service.name]));
  const pageLink = (target: number) => {
    const next = new URLSearchParams();
    if (query.serviceId) next.set("serviceId", query.serviceId);
    if (query.status) next.set("status", query.status);
    if (query.severity) next.set("severity", query.severity);
    next.set("page", String(target));
    return `/incidents?${next.toString()}`;
  };

  return (
    <div className="space-y-4">
      <form className="flex flex-wrap items-end gap-3 text-sm" action="/incidents">
        <label className="flex flex-col gap-1">
          <span className="text-slate-600">Service</span>
          <select name="serviceId" defaultValue={query.serviceId ?? ""} className="rounded-md border border-slate-300 bg-white px-2 py-1.5">
            <option value="">All services</option>
            {services.map((service) => (
              <option key={service.id} value={service.id}>
                {service.name}
              </option>
            ))}
          </select>
        </label>
        <label className="flex flex-col gap-1">
          <span className="text-slate-600">Status</span>
          <select name="status" defaultValue={query.status ?? ""} className="rounded-md border border-slate-300 bg-white px-2 py-1.5">
            <option value="">Any status</option>
            {STATUSES.map((status) => (
              <option key={status} value={status}>
                {humanize(status)}
              </option>
            ))}
          </select>
        </label>
        <label className="flex flex-col gap-1">
          <span className="text-slate-600">Severity</span>
          <select name="severity" defaultValue={query.severity ?? ""} className="rounded-md border border-slate-300 bg-white px-2 py-1.5">
            <option value="">Any severity</option>
            {SEVERITIES.map((severity) => (
              <option key={severity} value={severity}>
                {humanize(severity)}
              </option>
            ))}
          </select>
        </label>
        <button type="submit" className="rounded-md border border-slate-300 bg-white px-3 py-1.5 font-medium hover:bg-slate-50">
          Filter
        </button>
      </form>

      {page.content.length === 0 ? (
        <p className="rounded-md border border-dashed border-slate-300 bg-white p-8 text-center text-sm text-slate-500">
          No incidents match these filters.
        </p>
      ) : (
        <div className="overflow-hidden rounded-lg border border-slate-200 bg-white">
          <table className="w-full text-left text-sm">
            <thead className="bg-slate-50 text-xs uppercase tracking-wide text-slate-500">
              <tr>
                <th className="px-4 py-3">Incident</th>
                <th className="px-4 py-3">Service</th>
                <th className="px-4 py-3">Severity</th>
                <th className="px-4 py-3">Status</th>
                <th className="px-4 py-3">Detected</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-slate-100">
              {page.content.map((incident) => (
                <tr key={incident.id} className="hover:bg-slate-50">
                  <td className="px-4 py-3 font-medium">
                    <Link href={`/incidents/${incident.id}`} className="hover:underline">
                      {incident.title}
                    </Link>
                  </td>
                  <td className="px-4 py-3 text-slate-600">{serviceNames.get(incident.serviceId) ?? "Unknown"}</td>
                  <td className="px-4 py-3">
                    <SeverityBadge severity={incident.severity} />
                  </td>
                  <td className="px-4 py-3">
                    <StatusBadge status={incident.status} />
                  </td>
                  <td className="px-4 py-3 text-slate-600">{formatDateTime(incident.createdAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <nav aria-label="Pagination" className="flex items-center justify-between text-sm text-slate-600">
        <span>
          {page.totalElements} incident{page.totalElements === 1 ? "" : "s"}
          {page.totalPages > 1 ? ` · page ${page.page + 1} of ${page.totalPages}` : ""}
        </span>
        <span className="flex gap-3">
          {page.page > 0 && <Link href={pageLink(page.page - 1)} className="hover:underline">Previous</Link>}
          {page.page + 1 < page.totalPages && <Link href={pageLink(page.page + 1)} className="hover:underline">Next</Link>}
        </span>
      </nav>
    </div>
  );
}
