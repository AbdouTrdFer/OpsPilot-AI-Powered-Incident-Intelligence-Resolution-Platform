package com.opspilot.analysis;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Auditable record of one analysis run.
 *
 * <p>It stores which provider, model, and prompt version produced the result, which context items
 * were offered, which guardrail adjustments were applied, whether a fallback happened and why,
 * latency, token usage, and engineer feedback.
 * It never stores credentials.
 */
public record IncidentAnalysis(
		UUID id,
		UUID incidentId,
		String provider,
		String model,
		String promptVersion,
		AnalysisOutcome outcome,
		String fallbackReason,
		String summary,
		List<Hypothesis> hypotheses,
		List<RecommendedStep> nextSteps,
		List<CitedSource> sources,
		List<String> guardrailAdjustments,
		long latencyMillis,
		TokenUsage tokenUsage,
		Instant createdAt,
		AnalysisFeedback feedback) {

	public static final String DISCLAIMER =
		"AI-assisted hypotheses for human validation. Verify against the cited evidence before acting.";

	public IncidentAnalysis {
		Objects.requireNonNull(id, "id must not be null");
		Objects.requireNonNull(incidentId, "incidentId must not be null");
		Objects.requireNonNull(provider, "provider must not be null");
		Objects.requireNonNull(promptVersion, "promptVersion must not be null");
		Objects.requireNonNull(outcome, "outcome must not be null");
		Objects.requireNonNull(summary, "summary must not be null");
		Objects.requireNonNull(tokenUsage, "tokenUsage must not be null");
		Objects.requireNonNull(createdAt, "createdAt must not be null");
		hypotheses = List.copyOf(hypotheses);
		nextSteps = List.copyOf(nextSteps);
		sources = List.copyOf(sources);
		guardrailAdjustments = guardrailAdjustments == null ? List.of() : List.copyOf(guardrailAdjustments);
	}

	public IncidentAnalysis withFeedback(AnalysisFeedback newFeedback) {
		return new IncidentAnalysis(id, incidentId, provider, model, promptVersion, outcome, fallbackReason, summary,
			hypotheses, nextSteps, sources, guardrailAdjustments, latencyMillis, tokenUsage, createdAt, newFeedback);
	}

}
