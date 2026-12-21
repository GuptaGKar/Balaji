import { AlertCircle, Loader2 } from "lucide-react";

export function LoadProblem({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <div
      role="alert"
      className="rounded-2xl border border-red-200 bg-red-50 p-6 text-center text-red-800"
    >
      <AlertCircle className="mx-auto h-8 w-8" aria-hidden />
      <p className="mt-2 text-sm font-semibold">{message}</p>
      <button
        type="button"
        onClick={onRetry}
        className="mt-4 rounded-xl bg-red-600 px-4 py-2 text-sm font-bold text-white"
      >
        Try again
      </button>
    </div>
  );
}

export function LoadingNames() {
  return (
    <div className="flex h-64 items-center justify-center" role="status">
      <Loader2 className="h-8 w-8 animate-spin text-primary-600" aria-hidden />
      <span className="sr-only">Loading names</span>
    </div>
  );
}

/** One readable line for a failed load, naming the database update when that is the cause. */
export function loadMessage(detail: string, migration: string): string {
  return /does not exist|Could not find|schema cache/i.test(detail)
    ? `This page needs database update ${migration} first.`
    : "Names could not be loaded. Please try again.";
}
