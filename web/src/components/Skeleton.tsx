// Placeholder shown while a page's first data loads.
export default function PageSkeleton({ rows = 5 }: { rows?: number }) {
  return (
    <div role="status" aria-label="Loading" className="w-full animate-pulse space-y-3 p-1">
      <div className="h-24 rounded-2xl bg-slate-200/70" />
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className="h-14 rounded-2xl bg-slate-200/50" />
      ))}
    </div>
  );
}
