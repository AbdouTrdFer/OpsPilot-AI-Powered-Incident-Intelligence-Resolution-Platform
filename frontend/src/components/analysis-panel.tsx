import { runAnalysisAction, submitFeedbackAction } from "@/app/actions";
import { ActionForm } from "@/components/action-form";
import { ApiErrorNotice } from "@/components/api-error";
import { Field, Select, TextInput } from "@/components/fields";
import { api } from "@/lib/api";
import { confidencePercent, formatDateTime, humanize } from "@/lib/format";
import type { Analysis, AnalysisStatus } from "@/lib/types";
import { allows, currentUser } from "@/lib/user";

/**
 * AI analysis panel. Every claim is shown with the citation labels the backend validated, the
 * mandatory disclaimer is always visible, and a deterministic fallback is labelled as such so
 * responders know when they are not looking at model output.
 */
export async function AnalysisPanel({ incidentId }: { incidentId: string }) {
  let status: AnalysisStatus;
  let analyses: Analysis[];
  try {
    [status, analyses] = await Promise.all([api.analysisStatus(), api.listAnalyses(incidentId)]);
  } catch (error) {
    return <ApiErrorNotice error={error} />;
  }
  // The API returns analyses newest first.
  const latest = analyses[0];
  const canRespond = allows(await currentUser(), "RESPONDER");

  return (
    <section className="space-y-4 rounded-lg border border-violet-200 bg-white p-5">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h2 className="font-semibold">AI analysis</h2>
          <p className="text-xs text-slate-500">
            {status.aiEnabled ? `${status.provider} · ${status.model ?? "default model"}` : "Rule-based (no LLM configured)"} ·{" "}
            {status.promptVersion}
          </p>
        </div>
        {canRespond && (
          <ActionForm
            action={runAnalysisAction.bind(null, incidentId)}
            submitLabel={latest ? "Re-run analysis" : "Run analysis"}
            pendingLabel="Analyzing…"
            className="flex flex-col items-end gap-2"
          />
        )}
      </div>

      {latest ? (
        <AnalysisView analysis={latest} canReview={canRespond} />
      ) : (
        <p className="text-sm text-slate-500">
          No analysis yet. Analysis uses this incident&apos;s evidence and notes, similar resolved incidents and matching runbooks.
        </p>
      )}
      {analyses.length > 1 && <p className="text-xs text-slate-500">{analyses.length - 1} earlier run(s) are kept for audit.</p>}
    </section>
  );
}

function AnalysisView({ analysis, canReview }: { analysis: Analysis; canReview: boolean }) {
  const sourcesByLabel = new Map(analysis.sources.map((source) => [source.label, source]));
  const cite = (labels: string[]) =>
    labels.length === 0 ? (
      <span className="text-xs text-amber-700">uncited</span>
    ) : (
      labels.map((label) => (
        <span
          key={label}
          title={sourcesByLabel.get(label)?.title ?? label}
          className="mr-1 inline-flex rounded bg-violet-100 px-1.5 py-0.5 font-mono text-[11px] text-violet-800"
        >
          {label}
        </span>
      ))
    );

  return (
    <div className="space-y-4 text-sm">
      <p role="note" className="rounded-md bg-amber-50 p-2 text-xs text-amber-900">
        {analysis.disclaimer}
      </p>
      {analysis.outcome === "FALLBACK" && (
        <p className="rounded-md bg-slate-100 p-2 text-xs text-slate-700">
          Deterministic fallback used{analysis.fallbackReason ? `: ${analysis.fallbackReason}` : ""}.
        </p>
      )}
      <p className="text-slate-800">{analysis.summary}</p>

      <div className="space-y-2">
        <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">Hypotheses</h3>
        <ol className="space-y-3">
          {analysis.hypotheses.map((hypothesis, index) => (
            <li key={index} className="space-y-1">
              <div className="flex items-center justify-between gap-2">
                <span className="font-medium">{hypothesis.statement}</span>
                <span className="shrink-0 text-xs text-slate-600">{confidencePercent(hypothesis.confidence)}</span>
              </div>
              <div className="h-1.5 rounded bg-slate-100" aria-hidden>
                <div className="h-1.5 rounded bg-violet-500" style={{ width: confidencePercent(hypothesis.confidence) }} />
              </div>
              <p className="text-slate-600">{hypothesis.rationale}</p>
              <div>{cite(hypothesis.citations)}</div>
            </li>
          ))}
        </ol>
      </div>

      {analysis.nextSteps.length > 0 && (
        <div className="space-y-2">
          <h3 className="text-xs font-semibold uppercase tracking-wide text-slate-500">Recommended next steps</h3>
          <ol className="list-decimal space-y-2 pl-5">
            {analysis.nextSteps.map((step, index) => (
              <li key={index}>
                <span className="font-medium">{step.action}</span> <span className="text-slate-600">— {step.reason}</span>{" "}
                {cite(step.citations)}
              </li>
            ))}
          </ol>
        </div>
      )}

      <details className="text-xs text-slate-600">
        <summary className="cursor-pointer">Sources ({analysis.sources.length}) and run details</summary>
        <ul className="mt-2 space-y-1">
          {analysis.sources.map((source) => (
            <li key={source.label}>
              <span className="font-mono">{source.label}</span> {humanize(source.kind)}: {source.title}
            </li>
          ))}
        </ul>
        {analysis.guardrailAdjustments.length > 0 && (
          <ul className="mt-2 list-disc pl-4 text-amber-800">
            {analysis.guardrailAdjustments.map((adjustment) => (
              <li key={adjustment}>{adjustment}</li>
            ))}
          </ul>
        )}
        <p className="mt-2">
          {analysis.provider}
          {analysis.model ? ` (${analysis.model})` : ""} · {analysis.latencyMillis} ms · {analysis.inputTokens} in /{" "}
          {analysis.outputTokens} out tokens · {formatDateTime(analysis.createdAt)}
        </p>
      </details>

      <div className="border-t border-slate-100 pt-3">
        {analysis.feedback ? (
          <p className="text-xs text-slate-600">
            Reviewed as <span className="font-medium">{humanize(analysis.feedback.verdict)}</span>
            {analysis.feedback.comment ? `: “${analysis.feedback.comment}”` : ""}
          </p>
        ) : !canReview ? (
          <p className="text-xs text-slate-500">Not reviewed yet.</p>
        ) : (
          <ActionForm action={submitFeedbackAction.bind(null, analysis.id)} submitLabel="Submit review" className="flex flex-wrap items-end gap-2">
            <Field label="Was this useful?">
              <Select name="verdict" defaultValue="ACCEPTED">
                <option value="ACCEPTED">Accepted</option>
                <option value="PARTIALLY_HELPFUL">Partially helpful</option>
                <option value="REJECTED">Rejected</option>
              </Select>
            </Field>
            <Field label="Comment">
              <TextInput name="comment" maxLength={1000} placeholder="Optional" />
            </Field>
          </ActionForm>
        )}
      </div>
    </div>
  );
}
