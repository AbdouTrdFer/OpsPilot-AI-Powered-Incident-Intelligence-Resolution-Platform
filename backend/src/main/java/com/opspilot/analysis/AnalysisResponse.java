package com.opspilot.analysis;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * API view of an analysis. The {@code disclaimer} is always present so every client shows that the
 * content is a hypothesis for human validation.
 */
public record AnalysisResponse(
		UUID id,
		UUID incidentId,
		String disclaimer,
		String provider,
		String model,
		String promptVersion,
		AnalysisOutcome outcome,
		String fallbackReason,
		String summary,
		List<HypothesisView> hypotheses,
		List<StepView> nextSteps,
		List<SourceView> sources,
		List<String> guardrailAdjustments,
		long latencyMillis,
		long inputTokens,
		long outputTokens,
		Instant createdAt,
		FeedbackView feedback) {

	public static AnalysisResponse from(IncidentAnalysis analysis) {
		return new AnalysisResponse(
			analysis.id(),
			analysis.incidentId(),
			IncidentAnalysis.DISCLAIMER,
			analysis.provider(),
			analysis.model(),
			analysis.promptVersion(),
			analysis.outcome(),
			analysis.fallbackReason(),
			analysis.summary(),
			analysis.hypotheses().stream()
				.map(h -> new HypothesisView(h.statement(), round(h.confidence()), h.rationale(), h.citations()))
				.toList(),
			analysis.nextSteps().stream()
				.map(s -> new StepView(s.action(), s.reason(), s.citations()))
				.toList(),
			analysis.sources().stream()
				.map(s -> new SourceView(s.label(), s.kind(), s.referenceId(), s.title(),
					s.score() == null ? null : round(s.score())))
				.toList(),
			analysis.guardrailAdjustments(),
			analysis.latencyMillis(),
			analysis.tokenUsage().inputTokens(),
			analysis.tokenUsage().outputTokens(),
			analysis.createdAt(),
			analysis.feedback() == null ? null : new FeedbackView(
				analysis.feedback().verdict(), analysis.feedback().comment(), analysis.feedback().submittedAt()));
	}

	private static double round(double value) {
		return Math.round(value * 100.0) / 100.0;
	}

	public record HypothesisView(String statement, double confidence, String rationale, List<String> citations) {
	}

	public record StepView(String action, String reason, List<String> citations) {
	}

	public record SourceView(String label, SourceKind kind, UUID referenceId, String title, Double score) {
	}

	public record FeedbackView(FeedbackVerdict verdict, String comment, Instant submittedAt) {
	}

}
