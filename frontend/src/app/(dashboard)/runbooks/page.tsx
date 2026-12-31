import type { Metadata } from "next";
import { Suspense } from "react";
import { createRunbookAction } from "@/app/actions";
import { ActionForm } from "@/components/action-form";
import { Allowed } from "@/components/allowed";
import { ApiErrorNotice } from "@/components/api-error";
import { Field, Select, TextArea, TextInput } from "@/components/fields";
import { Skeleton } from "@/components/skeleton";
import { api } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import type { MonitoredService, Runbook } from "@/lib/types";

export const metadata: Metadata = { title: "Runbooks" };

export default function RunbooksPage(props: PageProps<"/runbooks">) {
  return (
    <section className="grid gap-6 lg:grid-cols-3">
      <div className="space-y-4 lg:col-span-2">
        <h1 className="text-2xl font-semibold tracking-tight">Runbooks</h1>
        <p className="text-sm text-slate-600">Runbooks are recommended on incidents and cited by AI analysis as R-labelled sources.</p>
        <Suspense fallback={<Skeleton label="Loading runbooks…" />}>
          <RunbookList searchParams={props.searchParams} />
        </Suspense>
      </div>
      <Suspense fallback={null}>
        <Allowed role="RESPONDER">
          <aside className="space-y-3 self-start rounded-lg border border-slate-200 bg-white p-5">
            <h2 className="font-semibold">New runbook</h2>
            <NewRunbookForm />
          </aside>
        </Allowed>
      </Suspense>
    </section>
  );
}

async function RunbookList({ searchParams }: { searchParams: Promise<Record<string, string | string[] | undefined>> }) {
  const params = await searchParams;
  const tag = typeof params.tag === "string" && params.tag.trim() ? params.tag.trim() : undefined;
  let runbooks: Runbook[];
  let services: MonitoredService[];
  try {
    [runbooks, services] = await Promise.all([api.listRunbooks({ tag }), api.listServices()]);
  } catch (error) {
    return <ApiErrorNotice error={error} />;
  }
  const serviceNames = new Map(services.map((service) => [service.id, service.name]));
  return (
    <div className="space-y-4">
      <form action="/runbooks" className="flex gap-2 text-sm">
        <input name="tag" defaultValue={tag ?? ""} placeholder="Filter by tag" className="rounded-md border border-slate-300 bg-white px-2 py-1.5" />
        <button type="submit" className="rounded-md border border-slate-300 bg-white px-3 py-1.5 font-medium hover:bg-slate-50">
          Filter
        </button>
      </form>
      {runbooks.length === 0 ? (
        <p className="rounded-md border border-dashed border-slate-300 bg-white p-6 text-sm text-slate-500">No runbooks found.</p>
      ) : (
        <ul className="space-y-4">
          {runbooks.map((runbook) => (
            <li key={runbook.id} id={runbook.id} className="space-y-2 rounded-lg border border-slate-200 bg-white p-4 text-sm target:ring-2 target:ring-violet-400">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h2 className="font-semibold">{runbook.title}</h2>
                <span className="text-xs text-slate-500">
                  {runbook.serviceId ? (serviceNames.get(runbook.serviceId) ?? "Unknown service") : "All services"} · updated{" "}
                  {formatDateTime(runbook.updatedAt)}
                </span>
              </div>
              {runbook.symptoms && <p className="text-slate-600">{runbook.symptoms}</p>}
              <pre className="whitespace-pre-wrap rounded-md bg-slate-50 p-3 font-mono text-xs text-slate-800">{runbook.steps}</pre>
              {runbook.tags.length > 0 && (
                <div className="flex flex-wrap gap-1">
                  {runbook.tags.map((item) => (
                    <a key={item} href={`/runbooks?tag=${encodeURIComponent(item)}`} className="rounded bg-slate-100 px-1.5 py-0.5 text-xs text-slate-700 hover:bg-slate-200">
                      #{item}
                    </a>
                  ))}
                </div>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}

async function NewRunbookForm() {
  let services: MonitoredService[];
  try {
    services = await api.listServices();
  } catch (error) {
    return <ApiErrorNotice error={error} />;
  }
  return (
    <ActionForm action={createRunbookAction} submitLabel="Create runbook" resetOnSuccess>
      <Field label="Service" hint="Leave empty for a cross-service runbook.">
        <Select name="serviceId" defaultValue="">
          <option value="">All services</option>
          {services.map((service) => (
            <option key={service.id} value={service.id}>
              {service.name}
            </option>
          ))}
        </Select>
      </Field>
      <Field label="Title">
        <TextInput name="title" required maxLength={150} />
      </Field>
      <Field label="Symptoms">
        <TextArea name="symptoms" maxLength={2000} />
      </Field>
      <Field label="Steps">
        <TextArea name="steps" required maxLength={10000} rows={5} />
      </Field>
      <Field label="Tags" hint="Comma separated, e.g. database, latency">
        <TextInput name="tags" />
      </Field>
    </ActionForm>
  );
}
