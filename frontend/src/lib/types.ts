// Types mirroring the OpsPilot REST API (see /v3/api-docs on the backend).

export type Role = "ADMIN" | "RESPONDER" | "VIEWER";
export type Severity = "LOW" | "MEDIUM" | "HIGH" | "CRITICAL";
export type IncidentStatus = "OPEN" | "INVESTIGATING" | "RESOLVED";
export type EvidenceType = "ALERT" | "LOG" | "METRIC" | "TRACE" | "DEPLOYMENT" | "CONFIG_CHANGE" | "OTHER";
export type IncidentEventType =
  | "CREATED"
  | "STATUS_CHANGED"
  | "NOTE_ADDED"
  | "EVIDENCE_ADDED"
  | "ANALYSIS_GENERATED"
  | "ANALYSIS_REVIEWED";
export type AnalysisOutcome = "GENERATED" | "FALLBACK";
export type FeedbackVerdict = "ACCEPTED" | "PARTIALLY_HELPFUL" | "REJECTED";
export type SourceKind = "EVIDENCE" | "NOTE" | "SIMILAR_INCIDENT" | "RUNBOOK";

export const ROLES: Role[] = ["VIEWER", "RESPONDER", "ADMIN"];
export const SEVERITIES: Severity[] = ["LOW", "MEDIUM", "HIGH", "CRITICAL"];
export const STATUSES: IncidentStatus[] = ["OPEN", "INVESTIGATING", "RESOLVED"];
export const EVIDENCE_TYPES: EvidenceType[] = [
  "ALERT",
  "LOG",
  "METRIC",
  "TRACE",
  "DEPLOYMENT",
  "CONFIG_CHANGE",
  "OTHER",
];

export interface User {
  id: string;
  username: string;
  displayName: string;
  role: Role;
  enabled: boolean;
  createdAt: string;
}

export interface Login {
  token: string;
  expiresAt: string;
  user: User;
}

export interface MonitoredService {
  id: string;
  name: string;
  description: string | null;
  createdAt: string;
}

export interface Incident {
  id: string;
  serviceId: string;
  title: string;
  description: string | null;
  severity: Severity;
  status: IncidentStatus;
  resolutionSummary: string | null;
  createdAt: string;
  updatedAt: string;
  resolvedAt: string | null;
}

export interface IncidentPage {
  content: Incident[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface IncidentEvent {
  id: string;
  type: IncidentEventType;
  previousStatus: IncidentStatus | null;
  currentStatus: IncidentStatus;
  summary: string;
  /** Username, or null for entries recorded before sign-in existed. */
  actor: string | null;
  occurredAt: string;
}

export interface Evidence {
  id: string;
  incidentId: string;
  type: EvidenceType;
  source: string | null;
  content: string;
  observedAt: string;
  recordedAt: string;
}

export interface Runbook {
  id: string;
  serviceId: string | null;
  title: string;
  symptoms: string | null;
  steps: string;
  tags: string[];
  createdAt: string;
  updatedAt: string;
}

export interface SimilarIncident {
  incidentId: string;
  serviceId: string;
  title: string;
  severity: Severity;
  resolutionSummary: string | null;
  resolvedAt: string | null;
  sameService: boolean;
  score: number;
}

export interface RunbookRecommendation {
  runbookId: string;
  serviceId: string | null;
  title: string;
  symptoms: string | null;
  tags: string[];
  score: number;
}

export interface Analysis {
  id: string;
  incidentId: string;
  disclaimer: string;
  provider: string;
  model: string | null;
  promptVersion: string;
  outcome: AnalysisOutcome;
  fallbackReason: string | null;
  summary: string;
  hypotheses: { statement: string; confidence: number; rationale: string; citations: string[] }[];
  nextSteps: { action: string; reason: string; citations: string[] }[];
  sources: { label: string; kind: SourceKind; referenceId: string; title: string; score: number | null }[];
  guardrailAdjustments: string[];
  latencyMillis: number;
  inputTokens: number;
  outputTokens: number;
  createdAt: string;
  feedback: { verdict: FeedbackVerdict; comment: string | null; submittedAt: string } | null;
}

export interface AnalysisStatus {
  provider: string;
  model: string | null;
  promptVersion: string;
  aiEnabled: boolean;
  fallbackProvider: string;
}

/** RFC 9457 problem details returned by the API on errors. */
export interface ProblemDetail {
  title?: string;
  detail?: string;
  status?: number;
}
