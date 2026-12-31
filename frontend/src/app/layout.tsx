import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: {
    default: "OpsPilot",
    template: "%s · OpsPilot",
  },
  description: "Incident intelligence and resolution dashboard",
};

export default function RootLayout({ children }: LayoutProps<"/">) {
  return (
    <html lang="en" className="h-full antialiased">
      <body className="flex min-h-full flex-col">
        <div className="flex flex-1 flex-col">{children}</div>
        <footer className="border-t border-slate-200 py-4 text-center text-xs text-slate-500">
          AI analyses are hypotheses for human validation. OpsPilot never executes remediation.
        </footer>
      </body>
    </html>
  );
}
