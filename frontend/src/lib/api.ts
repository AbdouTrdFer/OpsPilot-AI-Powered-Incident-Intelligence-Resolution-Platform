import { sessionToken } from "./session";
import type {
  Analysis,
  AnalysisStatus,
  Evidence,
  EvidenceType,
  FeedbackVerdict,
  Incident,
  IncidentEvent,
  IncidentPage,
  IncidentStatus,
  Login,
  MonitoredService,
  ProblemDetail,
  Role,
  Runbook,
  RunbookRecommendation,
  Severity,
  SimilarIncident,
  User,
} from "./types";

/**
 * Server-side client for the OpsPilot API. It is only imported by Server Components and Server
 * Actions, so the API URL and the session token stay on the server and the browser never needs
 * CORS access. Every call acts as the signed-in user, and the API decides what that user may do.
 */

export class ApiError extends Error {
  constructor(
    readonly status: number,
    readonly title: string,
    readonly detail: string | undefined,
  ) {
    super(detail ? `${title}: ${detail}` : title);
    this.name = "ApiError";
  }
}

export function apiBaseUrl(): string {
  return (process.env.OPSPILOT_API_URL ?? "http://localhost:8080").replace(/\/+$/, "");
}

async function request<T>(path: string, init?: { method?: string; body?: unknown }): Promise<T> {
  const headers: Record<string, string> = { Accept: "application/json" };
  if (init?.body !== undefined) {
    headers["Content-Type"] = "application/json";
  }
  const token = await sessionToken();
  if (token) {
    headers.Authorization = `Bearer ${token}`;
  }
  const response = await fetch(`${apiBaseUrl()}${path}`, {
    method: init?.method ?? "GET",
    headers,
    body: init?.body === undefined ? undefined : JSON.stringify(init.body),
  });
  if (!response.ok) {
    const problem = (await response.json().catch(() => null)) as ProblemDetail | null;
    throw new ApiError(response.status, problem?.title ?? response.statusText ?? "Request failed", problem?.detail);
  }
  if (response.status === 204) {
    return undefined as T;
  }
  return (await response.json()) as T;
}

export interface IncidentQuery {
  page?: number;
  size?: number;
  serviceId?: string;
  status?: IncidentStatus;
  severity?: Severity;
}

export function incidentQueryString(query: IncidentQuery): string {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(query)) {
    if (value !== undefined && value !== null && value !== "") {
      params.set(key, String(value));
    }
  }
  const encoded = params.toString();
  return encoded ? `?${encoded}` : "";
}

const id = (value: string) => encodeURIComponent(value);

export const api = {
  login: (body: { username: string; password: string }) => request<Login>("/api/v1/auth/login", { method: "POST", body }),
  logout: () => request<void>("/api/v1/auth/logout", { method: "POST" }),
  me: () => request<User>("/api/v1/auth/me"),

  listUsers: () => request<User[]>("/api/v1/users"),
  createUser: (body: { username: string; displayName?: string; password: string; role: Role }) =>
    request<User>("/api/v1/users", { method: "POST", body }),
  updateUser: (userId: string, body: { role?: Role; enabled?: boolean; password?: string }) =>
    request<User>(`/api/v1/users/${id(userId)}`, { method: "PATCH", body }),

  listServices: () => request<MonitoredService[]>("/api/v1/services"),
  registerService: (body: { name: string; description?: string }) =>
    request<MonitoredService>("/api/v1/services", { method: "POST", body }),

  listIncidents: (query: IncidentQuery = {}) =>
    request<IncidentPage>(`/api/v1/incidents${incidentQueryString(query)}`),
  getIncident: (incidentId: string) => request<Incident>(`/api/v1/incidents/${id(incidentId)}`),
  createIncident: (body: { serviceId: string; title: string; description?: string; severity: Severity }) =>
    request<Incident>("/api/v1/incidents", { method: "POST", body }),
  transitionIncident: (incidentId: string, body: { status: IncidentStatus; resolutionSummary?: string }) =>
    request<Incident>(`/api/v1/incidents/${id(incidentId)}/status`, { method: "PATCH", body }),
  listEvents: (incidentId: string) => request<IncidentEvent[]>(`/api/v1/incidents/${id(incidentId)}/events`),
  addNote: (incidentId: string, note: string) =>
    request<IncidentEvent>(`/api/v1/incidents/${id(incidentId)}/notes`, { method: "POST", body: { note } }),

  listEvidence: (incidentId: string) => request<Evidence[]>(`/api/v1/incidents/${id(incidentId)}/evidence`),
  addEvidence: (incidentId: string, body: { type: EvidenceType; source?: string; content: string }) =>
    request<Evidence>(`/api/v1/incidents/${id(incidentId)}/evidence`, { method: "POST", body }),

  listSimilar: (incidentId: string) =>
    request<SimilarIncident[]>(`/api/v1/incidents/${id(incidentId)}/similar`),
  listRunbookRecommendations: (incidentId: string) =>
    request<RunbookRecommendation[]>(`/api/v1/incidents/${id(incidentId)}/runbook-recommendations`),

  analysisStatus: () => request<AnalysisStatus>("/api/v1/analysis/status"),
  listAnalyses: (incidentId: string) => request<Analysis[]>(`/api/v1/incidents/${id(incidentId)}/analyses`),
  runAnalysis: (incidentId: string) =>
    request<Analysis>(`/api/v1/incidents/${id(incidentId)}/analyses`, { method: "POST" }),
  submitFeedback: (analysisId: string, body: { verdict: FeedbackVerdict; comment?: string }) =>
    request<Analysis>(`/api/v1/analyses/${id(analysisId)}/feedback`, { method: "PUT", body }),

  listRunbooks: (query: { serviceId?: string; tag?: string } = {}) =>
    request<Runbook[]>(`/api/v1/runbooks${incidentQueryString(query)}`),
  createRunbook: (body: { serviceId?: string; title: string; symptoms?: string; steps: string; tags: string[] }) =>
    request<Runbook>("/api/v1/runbooks", { method: "POST", body }),
};
