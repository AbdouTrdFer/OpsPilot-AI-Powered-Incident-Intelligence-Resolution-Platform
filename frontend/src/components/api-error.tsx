import { ApiError } from "@/lib/api";

/** Explains a failed backend call without leaking stack traces. */
export function ApiErrorNotice({ error }: { error: unknown }) {
  const message =
    error instanceof ApiError
      ? error.message
      : "The OpsPilot API could not be reached. Check that the backend is running and OPSPILOT_API_URL is correct.";
  return (
    <div role="alert" className="rounded-md border border-red-200 bg-red-50 p-4 text-sm text-red-800">
      {message}
    </div>
  );
}
