import type { Metadata } from "next";
import { Suspense } from "react";
import { createUserAction, updateUserAction } from "@/app/actions";
import { ActionForm } from "@/components/action-form";
import { Allowed } from "@/components/allowed";
import { ApiErrorNotice } from "@/components/api-error";
import { Field, Select, TextInput } from "@/components/fields";
import { Skeleton } from "@/components/skeleton";
import { api } from "@/lib/api";
import { formatDateTime, humanize } from "@/lib/format";
import { ROLES, type User } from "@/lib/types";
import { currentUser } from "@/lib/user";

export const metadata: Metadata = { title: "Users" };

const NOT_ALLOWED = (
  <p className="rounded-md border border-dashed border-slate-300 bg-white p-6 text-sm text-slate-600">
    Only administrators can manage users.
  </p>
);

export default function UsersPage() {
  return (
    <section className="space-y-4">
      <h1 className="text-2xl font-semibold tracking-tight">Users</h1>
      <p className="text-sm text-slate-600">
        Viewers read everything. Responders also work on incidents and runbooks. Administrators also register services and
        manage users.
      </p>
      <Suspense fallback={<Skeleton label="Loading users…" />}>
        <Allowed role="ADMIN" otherwise={NOT_ALLOWED}>
          <div className="grid gap-6 lg:grid-cols-3">
            <UserList />
            <aside className="space-y-3 self-start rounded-lg border border-slate-200 bg-white p-5">
              <h2 className="font-semibold">Add a user</h2>
              <ActionForm action={createUserAction} submitLabel="Create user" resetOnSuccess>
                <Field label="Username" hint="Letters, digits, dots, dashes and underscores.">
                  <TextInput name="username" required minLength={3} maxLength={50} autoComplete="off" autoCapitalize="none" />
                </Field>
                <Field label="Display name">
                  <TextInput name="displayName" maxLength={100} autoComplete="off" />
                </Field>
                <Field label="Initial password" hint="At least 12 characters.">
                  <TextInput name="password" type="password" required minLength={12} maxLength={72} autoComplete="new-password" />
                </Field>
                <Field label="Role">
                  <RoleSelect defaultValue="RESPONDER" />
                </Field>
              </ActionForm>
            </aside>
          </div>
        </Allowed>
      </Suspense>
    </section>
  );
}

function RoleSelect({ defaultValue }: { defaultValue: User["role"] }) {
  return (
    <Select name="role" defaultValue={defaultValue}>
      {ROLES.map((role) => (
        <option key={role} value={role}>
          {humanize(role)}
        </option>
      ))}
    </Select>
  );
}

async function UserList() {
  let users: User[];
  try {
    users = await api.listUsers();
  } catch (error) {
    return <ApiErrorNotice error={error} />;
  }
  const self = await currentUser();
  return (
    <ul className="divide-y divide-slate-100 self-start rounded-lg border border-slate-200 bg-white lg:col-span-2">
      {users.map((user) => (
        <li key={user.id} aria-label={user.username} className="space-y-3 p-4 text-sm">
          <div className="flex flex-wrap items-center gap-2">
            <span className="font-medium">{user.displayName}</span>
            <span className="text-slate-500">{user.username}</span>
            <span className="rounded bg-slate-100 px-1.5 py-0.5 text-xs font-medium text-slate-700">{humanize(user.role)}</span>
            {!user.enabled && <span className="rounded bg-red-100 px-1.5 py-0.5 text-xs font-medium text-red-800">Disabled</span>}
            <span className="ml-auto text-xs text-slate-500">Added {formatDateTime(user.createdAt)}</span>
          </div>
          {user.id === self?.id ? (
            <p className="text-xs text-slate-500">This is you. Another administrator can change your role or access.</p>
          ) : (
            <details>
              <summary className="cursor-pointer text-xs font-medium text-slate-600">Change access</summary>
              {/* The key resets the form to the stored values after each change. */}
              <ActionForm
                key={`${user.role}-${user.enabled}`}
                action={updateUserAction.bind(null, user.id)}
                submitLabel="Save"
                className="mt-3 grid items-end gap-3 sm:grid-cols-[1fr_1fr_1fr_auto]"
                resetOnSuccess
              >
                <Field label="Role">
                  <RoleSelect defaultValue={user.role} />
                </Field>
                <Field label="Access">
                  <Select name="enabled" defaultValue={String(user.enabled)}>
                    <option value="true">Enabled</option>
                    <option value="false">Disabled</option>
                  </Select>
                </Field>
                <Field label="New password">
                  <TextInput name="password" type="password" minLength={12} maxLength={72} autoComplete="new-password" placeholder="Unchanged" />
                </Field>
              </ActionForm>
            </details>
          )}
        </li>
      ))}
    </ul>
  );
}
