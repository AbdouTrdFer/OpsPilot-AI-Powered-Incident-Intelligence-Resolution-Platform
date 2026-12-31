import Link from "next/link";

export default function IncidentNotFound() {
  return (
    <div className="space-y-3 rounded-lg border border-slate-200 bg-white p-8 text-center">
      <h1 className="text-lg font-semibold">Incident not found</h1>
      <p className="text-sm text-slate-600">It may have been created against a different backend instance (storage is in-memory).</p>
      <Link href="/incidents" className="text-sm font-medium hover:underline">
        Back to incidents
      </Link>
    </div>
  );
}
