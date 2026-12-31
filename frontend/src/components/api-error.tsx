import { redirect } from "next/navigation";
import { ApiError } from "@/lib/api";
import { SESSION_ENDED_PATH } from "@/lib/user";

/** Explains a failed backend call without leaking stack traces, or asks to sign in again. */
export function ApiErrorNotice({ error }: { error: unknown }) {
  if (error instanceof ApiError && error.status === 401) redirect(SESSION_ENDED_PATH);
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
