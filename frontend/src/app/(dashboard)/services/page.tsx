import type { Metadata } from "next";
import Link from "next/link";
import { Suspense } from "react";
import { registerServiceAction } from "@/app/actions";
import { ActionForm } from "@/components/action-form";
import { Allowed } from "@/components/allowed";
import { ApiErrorNotice } from "@/components/api-error";
import { Field, TextInput } from "@/components/fields";
import { Skeleton } from "@/components/skeleton";
import { api } from "@/lib/api";
import { formatDateTime } from "@/lib/format";
import type { MonitoredService } from "@/lib/types";

export const metadata: Metadata = { title: "Services" };

export default function ServicesPage() {
  return (
    <section className="grid gap-6 lg:grid-cols-3">
      <div className="space-y-4 lg:col-span-2">
        <h1 className="text-2xl font-semibold tracking-tight">Monitored services</h1>
        <Suspense fallback={<Skeleton label="Loading services…" />}>
          <ServiceList />
        </Suspense>
      </div>
      <Suspense fallback={null}>
        <Allowed role="ADMIN">
          <aside className="space-y-3 self-start rounded-lg border border-slate-200 bg-white p-5">
            <h2 className="font-semibold">Register a service</h2>
            <ActionForm action={registerServiceAction} submitLabel="Register" resetOnSuccess>
              <Field label="Name">
                <TextInput name="name" required maxLength={100} placeholder="payments-api" />
              </Field>
              <Field label="Description">
                <TextInput name="description" maxLength={500} />
              </Field>
            </ActionForm>
          </aside>
        </Allowed>
      </Suspense>
    </section>
  );
}

async function ServiceList() {
  let services: MonitoredService[];
  try {
    services = await api.listServices();
  } catch (error) {
    return <ApiErrorNotice error={error} />;
  }
  if (services.length === 0) {
    return <p className="rounded-md border border-dashed border-slate-300 bg-white p-6 text-sm text-slate-500">No services registered yet.</p>;
  }
  return (
    <ul className="divide-y divide-slate-100 rounded-lg border border-slate-200 bg-white">
      {services.map((service) => (
        <li key={service.id} className="flex items-center justify-between gap-4 p-4 text-sm">
          <div>
            <div className="font-medium">{service.name}</div>
            {service.description && <div className="text-slate-600">{service.description}</div>}
            <div className="text-xs text-slate-500">Registered {formatDateTime(service.createdAt)}</div>
          </div>
          <Link href={`/incidents?serviceId=${service.id}`} className="shrink-0 text-sm hover:underline">
            Incidents →
          </Link>
        </li>
      ))}
    </ul>
  );
}
