import type { Metadata } from "next";
import Link from "next/link";
import { Suspense } from "react";
import { createIncidentAction } from "@/app/actions";
import { ActionForm } from "@/components/action-form";
import { Allowed } from "@/components/allowed";
import { ApiErrorNotice } from "@/components/api-error";
import { Field, Select, TextArea, TextInput } from "@/components/fields";
import { Skeleton } from "@/components/skeleton";
import { api } from "@/lib/api";
import { humanize } from "@/lib/format";
import { SEVERITIES, type MonitoredService } from "@/lib/types";

export const metadata: Metadata = { title: "New incident" };

export default function NewIncidentPage() {
  return (
    <section className="mx-auto max-w-2xl space-y-6">
      <h1 className="text-2xl font-semibold tracking-tight">Declare an incident</h1>
      <Suspense fallback={<Skeleton label="Loading services…" />}>
        <Allowed role="RESPONDER" otherwise={<p className="text-sm text-slate-600">Your role can read incidents but not declare them.</p>}>
          <NewIncidentForm />
        </Allowed>
      </Suspense>
    </section>
  );
}

async function NewIncidentForm() {
  let services: MonitoredService[];
  try {
    services = await api.listServices();
  } catch (error) {
    return <ApiErrorNotice error={error} />;
  }
  if (services.length === 0) {
    return (
      <p className="rounded-md border border-dashed border-slate-300 bg-white p-6 text-sm text-slate-600">
        Register a service first on the <Link href="/services" className="font-medium underline">services page</Link>.
      </p>
    );
  }
  return (
    <ActionForm action={createIncidentAction} submitLabel="Create incident" pendingLabel="Creating…" className="space-y-4 rounded-lg border border-slate-200 bg-white p-5">
      <Field label="Service">
        <Select name="serviceId" required defaultValue="">
          <option value="" disabled>
            Choose a service
          </option>
          {services.map((service) => (
            <option key={service.id} value={service.id}>
              {service.name}
            </option>
          ))}
        </Select>
      </Field>
      <Field label="Title">
        <TextInput name="title" required maxLength={150} placeholder="Checkout API returning 5xx" />
      </Field>
      <Field label="Severity">
        <Select name="severity" defaultValue="MEDIUM">
          {SEVERITIES.map((severity) => (
            <option key={severity} value={severity}>
              {humanize(severity)}
            </option>
          ))}
        </Select>
      </Field>
      <Field label="Description" hint="Symptoms and impact. Analysis and similar-incident search use this text.">
        <TextArea name="description" maxLength={1000} rows={4} />
      </Field>
    </ActionForm>
  );
}
