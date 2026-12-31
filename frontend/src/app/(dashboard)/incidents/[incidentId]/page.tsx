import Link from "next/link";
import { notFound } from "next/navigation";
import { Suspense } from "react";
import { addEvidenceAction, addNoteAction, transitionIncidentAction } from "@/app/actions";
import { ActionForm } from "@/components/action-form";
import { AnalysisPanel } from "@/components/analysis-panel";
import { ApiErrorNotice } from "@/components/api-error";
import { SeverityBadge, StatusBadge } from "@/components/badges";
import { Field, Select, TextArea, TextInput } from "@/components/fields";
import { RelatedPanel } from "@/components/related-panel";
import { Skeleton } from "@/components/skeleton";
import { api, ApiError } from "@/lib/api";
import { formatDateTime, humanize, nextStatus } from "@/lib/format";
import { allows, currentUser } from "@/lib/user";
import { EVIDENCE_TYPES, type Evidence, type Incident, type IncidentEvent } from "@/lib/types";

export default function IncidentPage(props: PageProps<"/incidents/[incidentId]">) {
  return (
    <div className="space-y-6">
      <Link href="/incidents" className="text-sm text-slate-600 hover:underline">
        ← All incidents
      </Link>
      <Suspense fallback={<Skeleton label="Loading incident…" />}>
        <IncidentDetail params={props.params} />
      </Suspense>
    </div>
  );
}

async function IncidentDetail({ params }: { params: Promise<{ incidentId: string }> }) {
  const { incidentId } = await params;
  let incident: Incident;
  let events: IncidentEvent[];
  let evidence: Evidence[];
  let serviceName: string | undefined;
  try {
    incident = await api.getIncident(incidentId);
    const [loadedEvents, loadedEvidence, services] = await Promise.all([
      api.listEvents(incidentId),
      api.listEvidence(incidentId),
      api.listServices(),
    ]);
    events = loadedEvents;
    evidence = loadedEvidence;
    serviceName = services.find((service) => service.id === incident.serviceId)?.name;
  } catch (error) {
    if (error instanceof ApiError && (error.status === 404 || error.status === 400)) {
      notFound();
    }
    return <ApiErrorNotice error={error} />;
  }

  const target = nextStatus(incident.status);
  const canRespond = allows(await currentUser(), "RESPONDER");

  return (
    <div className="grid gap-6 lg:grid-cols-3">
      <div className="space-y-6 lg:col-span-2">
        <header className="space-y-3 rounded-lg border border-slate-200 bg-white p-5">
          <div className="flex flex-wrap items-center gap-2">
            <SeverityBadge severity={incident.severity} />
            <StatusBadge status={incident.status} />
            <span className="text-sm text-slate-500">{serviceName ?? "Unknown service"}</span>
          </div>
          <h1 className="text-2xl font-semibold tracking-tight">{incident.title}</h1>
          {incident.description && <p className="whitespace-pre-wrap text-slate-700">{incident.description}</p>}
          <dl className="grid grid-cols-2 gap-2 text-sm sm:grid-cols-3">
            <div>
              <dt className="text-slate-500">Detected</dt>
              <dd>{formatDateTime(incident.createdAt)}</dd>
            </div>
            <div>
              <dt className="text-slate-500">Last update</dt>
              <dd>{formatDateTime(incident.updatedAt)}</dd>
            </div>
            <div>
              <dt className="text-slate-500">Resolved</dt>
              <dd>{formatDateTime(incident.resolvedAt)}</dd>
            </div>
          </dl>
          {incident.resolutionSummary && (
            <div className="rounded-md bg-emerald-50 p-3 text-sm text-emerald-900">
              <span className="font-medium">Resolution: </span>
              {incident.resolutionSummary}
            </div>
          )}
        </header>

        <Suspense fallback={<Skeleton label="Loading analysis…" />}>
          <AnalysisPanel incidentId={incident.id} />
        </Suspense>

        <section className="space-y-3 rounded-lg border border-slate-200 bg-white p-5">
          <h2 className="font-semibold">Evidence ({evidence.length})</h2>
          {evidence.length === 0 ? (
            <p className="text-sm text-slate-500">No evidence yet. Attach alerts, logs or deploy events so analysis has something to cite.</p>
          ) : (
            <ul className="space-y-3">
              {evidence.map((item) => (
                <li key={item.id} className="rounded-md border border-slate-100 bg-slate-50 p-3 text-sm">
                  <div className="mb-1 flex flex-wrap gap-2 text-xs text-slate-500">
                    <span className="font-semibold text-slate-700">{humanize(item.type)}</span>
                    {item.source && <span>from {item.source}</span>}
                    <span>observed {formatDateTime(item.observedAt)}</span>
                  </div>
                  <pre className="whitespace-pre-wrap break-words font-mono text-xs text-slate-800">{item.content}</pre>
                </li>
              ))}
            </ul>
          )}
          {canRespond && incident.status !== "RESOLVED" && (
            <details className="rounded-md border border-dashed border-slate-300 p-3">
              <summary className="cursor-pointer text-sm font-medium">Add evidence</summary>
              <ActionForm action={addEvidenceAction.bind(null, incident.id)} submitLabel="Attach evidence" resetOnSuccess className="mt-3 space-y-3">
                <div className="grid gap-3 sm:grid-cols-2">
                  <Field label="Type">
                    <Select name="type" defaultValue="LOG">
                      {EVIDENCE_TYPES.map((type) => (
                        <option key={type} value={type}>
                          {humanize(type)}
                        </option>
                      ))}
                    </Select>
                  </Field>
                  <Field label="Source" hint="Optional, e.g. grafana or loki">
                    <TextInput name="source" maxLength={100} />
                  </Field>
                </div>
                <Field label="Content">
                  <TextArea name="content" required maxLength={4000} rows={4} />
                </Field>
              </ActionForm>
            </details>
          )}
        </section>

        <section className="space-y-3 rounded-lg border border-slate-200 bg-white p-5">
          <h2 className="font-semibold">Timeline</h2>
          <ol className="space-y-3 border-l border-slate-200 pl-4">
            {events.map((event) => (
              <li key={event.id} className="text-sm">
                <div className="text-xs text-slate-500">
                  {formatDateTime(event.occurredAt)} · {humanize(event.type)}
                  {event.actor && ` · ${event.actor}`}
                </div>
                <div className="text-slate-800">{event.summary}</div>
              </li>
            ))}
          </ol>
          {canRespond && (
            <ActionForm action={addNoteAction.bind(null, incident.id)} submitLabel="Add note" resetOnSuccess>
              <Field label="Investigation note">
                <TextArea name="note" required maxLength={2000} placeholder="What did you check or change?" />
              </Field>
            </ActionForm>
          )}
        </section>
      </div>

      <aside className="space-y-6">
        <section className="space-y-3 rounded-lg border border-slate-200 bg-white p-5">
          <h2 className="font-semibold">Lifecycle</h2>
          {target === null ? (
            <p className="text-sm text-slate-500">This incident is resolved. Resolved incidents feed similar-incident search.</p>
          ) : !canRespond ? (
            <p className="text-sm text-slate-500">Responders move this incident forward. Your role is read-only.</p>
          ) : (
            <ActionForm
              action={transitionIncidentAction.bind(null, incident.id)}
              submitLabel={target === "RESOLVED" ? "Resolve incident" : "Start investigating"}
            >
              <input type="hidden" name="status" value={target} />
              {target === "RESOLVED" && (
                <Field label="Resolution summary" hint="Required. Future analyses cite this.">
                  <TextArea name="resolutionSummary" required maxLength={4000} />
                </Field>
              )}
            </ActionForm>
          )}
        </section>
        <Suspense fallback={<Skeleton label="Finding related knowledge…" />}>
          <RelatedPanel incidentId={incident.id} />
        </Suspense>
      </aside>
    </div>
  );
}
