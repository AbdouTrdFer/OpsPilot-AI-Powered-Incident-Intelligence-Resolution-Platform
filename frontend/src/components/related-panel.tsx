import Link from "next/link";
import { ApiErrorNotice } from "@/components/api-error";
import { SeverityBadge } from "@/components/badges";
import { api } from "@/lib/api";
import type { RunbookRecommendation, SimilarIncident } from "@/lib/types";

/** Similar resolved incidents and runbook recommendations from the retrieval API (TF-IDF). */
export async function RelatedPanel({ incidentId }: { incidentId: string }) {
  let similar: SimilarIncident[];
  let runbooks: RunbookRecommendation[];
  try {
    [similar, runbooks] = await Promise.all([api.listSimilar(incidentId), api.listRunbookRecommendations(incidentId)]);
  } catch (error) {
    return <ApiErrorNotice error={error} />;
  }
  const score = (value: number) => `${Math.round(value * 100)}% match`;

  return (
    <>
      <section className="space-y-3 rounded-lg border border-slate-200 bg-white p-5">
        <h2 className="font-semibold">Similar resolved incidents</h2>
        {similar.length === 0 ? (
          <p className="text-sm text-slate-500">No sufficiently similar resolved incident.</p>
        ) : (
          <ul className="space-y-3 text-sm">
            {similar.map((match) => (
              <li key={match.incidentId} className="space-y-1">
                <div className="flex items-center gap-2">
                  <SeverityBadge severity={match.severity} />
                  <Link href={`/incidents/${match.incidentId}`} className="font-medium hover:underline">
                    {match.title}
                  </Link>
                </div>
                <div className="text-xs text-slate-500">
                  {score(match.score)}
                  {match.sameService ? " · same service" : ""}
                </div>
                {match.resolutionSummary && <p className="text-slate-600">{match.resolutionSummary}</p>}
              </li>
            ))}
          </ul>
        )}
      </section>
      <section className="space-y-3 rounded-lg border border-slate-200 bg-white p-5">
        <h2 className="font-semibold">Recommended runbooks</h2>
        {runbooks.length === 0 ? (
          <p className="text-sm text-slate-500">No matching runbook.</p>
        ) : (
          <ul className="space-y-2 text-sm">
            {runbooks.map((runbook) => (
              <li key={runbook.runbookId}>
                <Link href={`/runbooks#${runbook.runbookId}`} className="font-medium hover:underline">
                  {runbook.title}
                </Link>
                <div className="text-xs text-slate-500">
                  {score(runbook.score)}
                  {runbook.tags.length > 0 ? ` · ${runbook.tags.join(", ")}` : ""}
                </div>
              </li>
            ))}
          </ul>
        )}
      </section>
    </>
  );
}
