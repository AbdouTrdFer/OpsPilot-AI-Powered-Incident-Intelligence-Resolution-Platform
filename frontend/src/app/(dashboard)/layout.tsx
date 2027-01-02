import Link from "next/link";
import { Suspense } from "react";
import { signOutAction } from "@/app/actions";
import { humanize } from "@/lib/format";
import { currentUser } from "@/lib/user";

const navigation = [
  { href: "/incidents", label: "Incidents" },
  { href: "/services", label: "Services" },
  { href: "/runbooks", label: "Runbooks" },
];

export default function DashboardLayout({ children }: LayoutProps<"/">) {
  return (
    <>
      <header className="border-b border-slate-200 bg-white">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center gap-x-8 gap-y-2 px-6 py-4">
          <Link href="/" className="text-lg font-semibold tracking-tight text-slate-900">
            OpsPilot
          </Link>
          <nav aria-label="Main" className="flex gap-6 text-sm font-medium text-slate-600">
            {navigation.map((item) => (
              <Link key={item.href} href={item.href} className="hover:text-slate-900">
                {item.label}
              </Link>
            ))}
            <Suspense fallback={null}>
              <UsersLink />
            </Suspense>
          </nav>
          <div className="ml-auto">
            <Suspense fallback={null}>
              <Account />
            </Suspense>
          </div>
        </div>
      </header>
      <main className="mx-auto w-full max-w-6xl flex-1 px-6 py-8">{children}</main>
    </>
  );
}

async function UsersLink() {
  const user = await currentUser();
  return user?.role === "ADMIN" ? (
    <Link href="/users" className="hover:text-slate-900">
      Users
    </Link>
  ) : null;
}

async function Account() {
  const user = await currentUser();
  return (
    <form action={signOutAction} className="flex items-center gap-3 text-sm">
      {user && (
        <span className="text-slate-600">
          {user.displayName}{" "}
          <span className="rounded bg-slate-100 px-1.5 py-0.5 text-xs font-medium text-slate-700">{humanize(user.role)}</span>
        </span>
      )}
      <button type="submit" className="rounded-md border border-slate-300 bg-white px-3 py-1.5 font-medium hover:bg-slate-50">
        Sign out
      </button>
    </form>
  );
}
