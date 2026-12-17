"use client";

import { useActionState, useEffect, useRef, type ReactNode } from "react";
import { initialFormState, type FormState } from "@/lib/forms";

interface ActionFormProps {
  action: (state: FormState, form: FormData) => Promise<FormState>;
  submitLabel: string;
  pendingLabel?: string;
  className?: string;
  /** Reset the inputs after a successful submission (useful for notes and evidence). */
  resetOnSuccess?: boolean;
  children?: ReactNode;
}

/**
 * Wraps a Server Action with pending state and inline error reporting. Field markup is passed in as
 * children so it can stay server-rendered.
 */
export function ActionForm({
  action,
  submitLabel,
  pendingLabel = "Saving…",
  className,
  resetOnSuccess = false,
  children,
}: ActionFormProps) {
  const [state, formAction, pending] = useActionState(action, initialFormState);
  const formRef = useRef<HTMLFormElement>(null);
  const wasPending = useRef(false);

  useEffect(() => {
    if (wasPending.current && !pending && !state.error && resetOnSuccess) {
      formRef.current?.reset();
    }
    wasPending.current = pending;
  }, [pending, state, resetOnSuccess]);

  return (
    <form ref={formRef} action={formAction} className={className ?? "space-y-3"}>
      {children}
      {state.error && (
        <p role="alert" className="text-sm text-red-700">
          {state.error}
        </p>
      )}
      <button
        type="submit"
        disabled={pending}
        className="rounded-md bg-slate-900 px-3 py-1.5 text-sm font-medium text-white hover:bg-slate-700 disabled:cursor-wait disabled:opacity-60"
      >
        {pending ? pendingLabel : submitLabel}
      </button>
    </form>
  );
}
