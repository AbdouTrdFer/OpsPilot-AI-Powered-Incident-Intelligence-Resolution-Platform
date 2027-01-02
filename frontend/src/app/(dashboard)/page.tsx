import Link from "next/link";

const steps = [
  { title: "Register services", body: "Catalogue the systems you operate.", href: "/services" },
  { title: "Track incidents", body: "Open, investigate, and resolve with a full timeline.", href: "/incidents" },
  { title: "Capture runbooks", body: "Keep procedures next to the incidents they solve.", href: "/runbooks" },
];

export default function Home() {
  return (
    <section className="space-y-8">
      <div className="space-y-2">
        <h1 className="text-3xl font-semibold tracking-tight">From incident detection to intelligent resolution</h1>
        <p className="max-w-2xl text-slate-600">
          OpsPilot correlates evidence, similar past incidents, and runbooks into evidence-backed root-cause
          hypotheses that an engineer validates before acting.
        </p>
      </div>
      <ul className="grid gap-4 sm:grid-cols-3">
        {steps.map((step) => (
          <li key={step.href}>
            <Link
              href={step.href}
              className="block h-full rounded-lg border border-slate-200 bg-white p-5 shadow-sm hover:border-slate-400"
            >
              <h2 className="font-medium">{step.title}</h2>
              <p className="mt-1 text-sm text-slate-600">{step.body}</p>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  );
}
