import type { Metadata } from "next";
import Link from "next/link";
import "./globals.css";

export const metadata: Metadata = {
  title: {
    default: "OpsPilot",
    template: "%s · OpsPilot",
  },
  description: "Incident intelligence and resolution dashboard",
};

const navigation = [
  { href: "/incidents", label: "Incidents" },
  { href: "/services", label: "Services" },
  { href: "/runbooks", label: "Runbooks" },
];

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="en" className="h-full antialiased">
      <body className="flex min-h-full flex-col">
        <header className="border-b border-slate-200 bg-white">
          <div className="mx-auto flex max-w-6xl items-center gap-8 px-6 py-4">
            <Link href="/" className="text-lg font-semibold tracking-tight text-slate-900">
              OpsPilot
            </Link>
            <nav aria-label="Main" className="flex gap-6 text-sm font-medium text-slate-600">
              {navigation.map((item) => (
                <Link key={item.href} href={item.href} className="hover:text-slate-900">
                  {item.label}
                </Link>
              ))}
            </nav>
          </div>
        </header>
        <main className="mx-auto w-full max-w-6xl flex-1 px-6 py-8">{children}</main>
        <footer className="border-t border-slate-200 py-4 text-center text-xs text-slate-500">
          AI analyses are hypotheses for human validation. OpsPilot never executes remediation.
        </footer>
      </body>
    </html>
  );
}
