export function Skeleton({ label }: { label: string }) {
  return (
    <div aria-busy="true" className="animate-pulse rounded-md border border-slate-200 bg-white p-6 text-sm text-slate-500">
      {label}
    </div>
  );
}
