"use client"; // Error boundaries must be Client Components.

import { useEffect } from "react";

/**
 * Last-resort boundary for unexpected rendering failures. Expected API failures are handled inline
 * by ApiErrorNotice, so reaching this means a bug; the message stays generic and the details go to
 * the browser console (the server log has the full stack trace under the error digest).
 */
export default function ErrorBoundary({ error, retry }: { error: unknown; retry: () => void }) {
  useEffect(() => {
    console.error(error);
  }, [error]);

  const digest = typeof error === "object" && error !== null && "digest" in error ? String(error.digest) : null;

  return (
    <div role="alert" className="mx-auto max-w-lg space-y-3 rounded-lg border border-red-200 bg-white p-8 text-center">
      <h1 className="text-lg font-semibold">Something went wrong</h1>
      <p className="text-sm text-slate-600">
        This page failed to render. Your data is safe; nothing was changed by this error.
      </p>
      {digest && <p className="font-mono text-xs text-slate-500">Reference: {digest}</p>}
      <button
        type="button"
        onClick={() => retry()}
        className="rounded-md bg-slate-900 px-4 py-2 text-sm font-medium text-white hover:bg-slate-700"
      >
        Try again
      </button>
    </div>
  );
}
