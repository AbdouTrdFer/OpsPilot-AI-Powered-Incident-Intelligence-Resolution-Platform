import {
  EVIDENCE_TYPES,
  ROLES,
  SEVERITIES,
  STATUSES,
  type EvidenceType,
  type FeedbackVerdict,
  type IncidentStatus,
  type Role,
  type Severity,
} from "./types";

/**
 * Pure parsers that turn submitted form data into API request bodies. They mirror the backend
 * bean-validation limits so users get an immediate, specific message instead of a 400 round trip;
 * the backend remains the source of truth and still validates everything.
 */

export type ParseResult<T> = { ok: true; value: T } | { ok: false; error: string };

export interface FormState {
  error: string | null;
}

export const initialFormState: FormState = { error: null };

function text(form: FormData, name: string): string {
  const value = form.get(name);
  return typeof value === "string" ? value.trim() : "";
}

function optional(value: string): string | undefined {
  return value === "" ? undefined : value;
}

function oneOf<T extends string>(value: string, allowed: readonly T[]): value is T {
  return (allowed as readonly string[]).includes(value);
}

/** Passwords are taken literally: spaces at the start or end are part of the password. */
function secret(form: FormData, name: string): string {
  const value = form.get(name);
  return typeof value === "string" ? value : "";
}

export function parseSignIn(form: FormData): ParseResult<{ username: string; password: string }> {
  const username = text(form, "username");
  const password = secret(form, "password");
  if (!username || !password) return { ok: false, error: "Enter your username and password." };
  return { ok: true, value: { username, password } };
}

const PASSWORD_RULE = "The password must be 12 to 72 characters.";
const validPassword = (password: string) => password.length >= 12 && password.length <= 72;

export function parseCreateUser(
  form: FormData,
): ParseResult<{ username: string; displayName?: string; password: string; role: Role }> {
  const username = text(form, "username");
  const displayName = text(form, "displayName");
  const password = secret(form, "password");
  const role = text(form, "role");
  if (!/^[A-Za-z0-9._-]{3,50}$/.test(username)) {
    return { ok: false, error: "The username must be 3 to 50 letters, digits, dots, dashes or underscores." };
  }
  if (displayName.length > 100) return { ok: false, error: "The display name must be at most 100 characters." };
  if (!validPassword(password)) return { ok: false, error: PASSWORD_RULE };
  if (!oneOf(role, ROLES)) return { ok: false, error: "Choose a role." };
  return { ok: true, value: { username, displayName: optional(displayName), password, role } };
}

export function parseUpdateUser(form: FormData): ParseResult<{ role: Role; enabled: boolean; password?: string }> {
  const role = text(form, "role");
  const password = secret(form, "password");
  if (!oneOf(role, ROLES)) return { ok: false, error: "Choose a role." };
  if (password && !validPassword(password)) return { ok: false, error: PASSWORD_RULE };
  return { ok: true, value: { role, enabled: text(form, "enabled") === "true", password: optional(password) } };
}

export function parseCreateIncident(
  form: FormData,
): ParseResult<{ serviceId: string; title: string; description?: string; severity: Severity }> {
  const serviceId = text(form, "serviceId");
  const title = text(form, "title");
  const description = text(form, "description");
  const severity = text(form, "severity");
  if (!serviceId) return { ok: false, error: "Choose the affected service." };
  if (!title) return { ok: false, error: "A title is required." };
  if (title.length > 150) return { ok: false, error: "The title must be at most 150 characters." };
  if (description.length > 1000) return { ok: false, error: "The description must be at most 1000 characters." };
  if (!oneOf(severity, SEVERITIES)) return { ok: false, error: "Choose a severity." };
  return { ok: true, value: { serviceId, title, description: optional(description), severity } };
}

export function parseTransition(
  form: FormData,
): ParseResult<{ status: IncidentStatus; resolutionSummary?: string }> {
  const status = text(form, "status");
  const resolutionSummary = text(form, "resolutionSummary");
  if (!oneOf(status, STATUSES)) return { ok: false, error: "Unknown target status." };
  if (status === "RESOLVED" && !resolutionSummary) {
    return { ok: false, error: "Describe how the incident was resolved." };
  }
  if (resolutionSummary.length > 4000) {
    return { ok: false, error: "The resolution summary must be at most 4000 characters." };
  }
  return { ok: true, value: { status, resolutionSummary: optional(resolutionSummary) } };
}

export function parseNote(form: FormData): ParseResult<string> {
  const note = text(form, "note");
  if (!note) return { ok: false, error: "The note cannot be empty." };
  if (note.length > 2000) return { ok: false, error: "The note must be at most 2000 characters." };
  return { ok: true, value: note };
}

export function parseEvidence(
  form: FormData,
): ParseResult<{ type: EvidenceType; source?: string; content: string }> {
  const type = text(form, "type");
  const source = text(form, "source");
  const content = text(form, "content");
  if (!oneOf(type, EVIDENCE_TYPES)) return { ok: false, error: "Choose an evidence type." };
  if (!content) return { ok: false, error: "Evidence content cannot be empty." };
  if (content.length > 4000) return { ok: false, error: "Evidence content must be at most 4000 characters." };
  if (source.length > 100) return { ok: false, error: "The source must be at most 100 characters." };
  return { ok: true, value: { type, source: optional(source), content } };
}

const VERDICTS: FeedbackVerdict[] = ["ACCEPTED", "PARTIALLY_HELPFUL", "REJECTED"];

export function parseFeedback(form: FormData): ParseResult<{ verdict: FeedbackVerdict; comment?: string }> {
  const verdict = text(form, "verdict");
  const comment = text(form, "comment");
  if (!oneOf(verdict, VERDICTS)) return { ok: false, error: "Choose a verdict." };
  if (comment.length > 1000) return { ok: false, error: "The comment must be at most 1000 characters." };
  return { ok: true, value: { verdict, comment: optional(comment) } };
}

export function parseRunbook(
  form: FormData,
): ParseResult<{ serviceId?: string; title: string; symptoms?: string; steps: string; tags: string[] }> {
  const serviceId = text(form, "serviceId");
  const title = text(form, "title");
  const symptoms = text(form, "symptoms");
  const steps = text(form, "steps");
  const tags = text(form, "tags")
    .split(",")
    .map((tag) => tag.trim().toLowerCase())
    .filter((tag, index, all) => tag !== "" && all.indexOf(tag) === index);
  if (!title) return { ok: false, error: "A title is required." };
  if (title.length > 150) return { ok: false, error: "The title must be at most 150 characters." };
  if (symptoms.length > 2000) return { ok: false, error: "Symptoms must be at most 2000 characters." };
  if (!steps) return { ok: false, error: "Runbook steps are required." };
  if (steps.length > 10000) return { ok: false, error: "Steps must be at most 10000 characters." };
  if (tags.length > 20) return { ok: false, error: "Use at most 20 tags." };
  if (tags.some((tag) => tag.length > 40)) return { ok: false, error: "Each tag must be at most 40 characters." };
  return {
    ok: true,
    value: { serviceId: optional(serviceId), title, symptoms: optional(symptoms), steps, tags },
  };
}

export function parseService(form: FormData): ParseResult<{ name: string; description?: string }> {
  const name = text(form, "name");
  const description = text(form, "description");
  if (!name) return { ok: false, error: "A service name is required." };
  if (name.length > 100) return { ok: false, error: "The name must be at most 100 characters." };
  if (description.length > 500) return { ok: false, error: "The description must be at most 500 characters." };
  return { ok: true, value: { name, description: optional(description) } };
}
