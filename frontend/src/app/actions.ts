"use server";

import { refresh, revalidatePath } from "next/cache";
import { redirect } from "next/navigation";
import { api, ApiError } from "@/lib/api";
import {
  parseCreateIncident,
  parseCreateUser,
  parseEvidence,
  parseFeedback,
  parseNote,
  parseRunbook,
  parseService,
  parseSignIn,
  parseTransition,
  parseUpdateUser,
  type FormState,
  type ParseResult,
} from "@/lib/forms";
import { endSession, safeReturnPath, startSession } from "@/lib/session";
import { SESSION_ENDED_PATH } from "@/lib/user";

/*
 * Server Actions for every dashboard mutation. Each action validates the form with the shared
 * parsers, calls the backend through the server-side client, and returns a FormState whose error is
 * shown next to the form. Backend problem details are surfaced as-is; network failures become a
 * generic message so internals are not leaked to the browser. Authorization is not repeated here:
 * each call carries the user's own token, and the API rejects what their role does not allow.
 */

async function run<T>(parsed: ParseResult<T>, mutate: (value: T) => Promise<unknown>): Promise<FormState> {
  if (!parsed.ok) {
    return { error: parsed.error };
  }
  try {
    await mutate(parsed.value);
  } catch (error) {
    return { error: describe(error) };
  }
  return { error: null };
}

function describe(error: unknown): string {
  if (error instanceof ApiError) {
    if (error.status === 401) redirect(SESSION_ENDED_PATH);
    return error.message;
  }
  return "The OpsPilot API could not be reached. Try again in a moment.";
}

export async function signInAction(_: FormState, form: FormData): Promise<FormState> {
  const parsed = parseSignIn(form);
  if (!parsed.ok) {
    return { error: parsed.error };
  }
  try {
    const { token, expiresAt } = await api.login(parsed.value);
    await startSession(token, expiresAt);
  } catch (error) {
    // Here 401 means wrong credentials, not an ended session.
    return { error: error instanceof ApiError && error.status === 401 ? "Invalid username or password." : describe(error) };
  }
  redirect(safeReturnPath(form.get("next")?.toString()));
}

export async function signOutAction(): Promise<void> {
  // If the API is unreachable the session still expires there; this browser forgets it either way.
  await api.logout().catch(() => undefined);
  await endSession();
  redirect("/login");
}

export async function createUserAction(_: FormState, form: FormData): Promise<FormState> {
  const state = await run(parseCreateUser(form), (body) => api.createUser(body));
  if (!state.error) refresh();
  return state;
}

export async function updateUserAction(userId: string, _: FormState, form: FormData): Promise<FormState> {
  const state = await run(parseUpdateUser(form), (body) => api.updateUser(userId, body));
  if (!state.error) refresh();
  return state;
}

export async function createIncidentAction(_: FormState, form: FormData): Promise<FormState> {
  const parsed = parseCreateIncident(form);
  if (!parsed.ok) {
    return { error: parsed.error };
  }
  let incidentId: string;
  try {
    incidentId = (await api.createIncident(parsed.value)).id;
  } catch (error) {
    return { error: describe(error) };
  }
  revalidatePath("/incidents");
  redirect(`/incidents/${incidentId}`);
}

export async function transitionIncidentAction(incidentId: string, _: FormState, form: FormData): Promise<FormState> {
  const state = await run(parseTransition(form), (body) => api.transitionIncident(incidentId, body));
  if (!state.error) refresh();
  return state;
}

export async function addNoteAction(incidentId: string, _: FormState, form: FormData): Promise<FormState> {
  const state = await run(parseNote(form), (note) => api.addNote(incidentId, note));
  if (!state.error) refresh();
  return state;
}

export async function addEvidenceAction(incidentId: string, _: FormState, form: FormData): Promise<FormState> {
  const state = await run(parseEvidence(form), (body) => api.addEvidence(incidentId, body));
  if (!state.error) refresh();
  return state;
}

export async function runAnalysisAction(incidentId: string): Promise<FormState> {
  const state = await run({ ok: true, value: incidentId }, (id) => api.runAnalysis(id));
  if (!state.error) refresh();
  return state;
}

export async function submitFeedbackAction(analysisId: string, _: FormState, form: FormData): Promise<FormState> {
  const state = await run(parseFeedback(form), (body) => api.submitFeedback(analysisId, body));
  if (!state.error) refresh();
  return state;
}

export async function createRunbookAction(_: FormState, form: FormData): Promise<FormState> {
  const state = await run(parseRunbook(form), (body) => api.createRunbook(body));
  if (!state.error) refresh();
  return state;
}

export async function registerServiceAction(_: FormState, form: FormData): Promise<FormState> {
  const state = await run(parseService(form), (body) => api.registerService(body));
  if (!state.error) refresh();
  return state;
}
