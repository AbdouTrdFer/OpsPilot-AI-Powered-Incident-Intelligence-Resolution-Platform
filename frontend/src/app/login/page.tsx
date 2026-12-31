import type { Metadata } from "next";
import { Suspense } from "react";
import { signInAction } from "@/app/actions";
import { ActionForm } from "@/components/action-form";
import { Field, TextInput } from "@/components/fields";
import { Skeleton } from "@/components/skeleton";

export const metadata: Metadata = { title: "Sign in" };

export default function LoginPage(props: PageProps<"/login">) {
  return (
    <main className="mx-auto flex w-full max-w-sm flex-1 flex-col justify-center gap-6 px-6 py-12">
      <div className="space-y-1 text-center">
        <p className="text-lg font-semibold tracking-tight">OpsPilot</p>
        <h1 className="text-2xl font-semibold tracking-tight">Sign in</h1>
      </div>
      <Suspense fallback={<Skeleton label="Loading…" />}>
        <SignInForm searchParams={props.searchParams} />
      </Suspense>
    </main>
  );
}

async function SignInForm({ searchParams }: { searchParams: Promise<Record<string, string | string[] | undefined>> }) {
  const params = await searchParams;
  return (
    <div className="space-y-4 rounded-lg border border-slate-200 bg-white p-6">
      {params.ended !== undefined && (
        <p role="status" className="rounded-md bg-amber-50 p-2 text-sm text-amber-900">
          Your session has ended. Sign in again to continue.
        </p>
      )}
      <ActionForm action={signInAction} submitLabel="Sign in" pendingLabel="Signing in…" className="space-y-4">
        <input type="hidden" name="next" value={typeof params.next === "string" ? params.next : ""} />
        <Field label="Username">
          <TextInput name="username" required autoComplete="username" autoCapitalize="none" maxLength={100} autoFocus />
        </Field>
        <Field label="Password">
          <TextInput name="password" type="password" required autoComplete="current-password" maxLength={200} />
        </Field>
      </ActionForm>
    </div>
  );
}
