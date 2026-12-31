package com.opspilot.analysis;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * Post-generation checks applied to every draft, whichever generator produced it.
 *
 * <ul>
 * <li>Citations must resolve to labels in the analysis context; unknown ones are removed.</li>
 * <li>Confidence is clamped to {@code [0, 1]}; hypotheses without citations are capped at
 * {@value #UNCITED_CONFIDENCE_CAP} because nothing in the evidence supports them.</li>
 * <li>Text fields and list sizes are bounded.</li>
 * <li>Steps that look destructive are marked as requiring human approval.</li>
 * </ul>
 *
 * If no usable hypothesis remains, an {@link AnalysisGenerationException} is thrown so the
 * orchestrator can fall back.
 */
@Component
public class AnalysisGuardrails {

	static final double UNCITED_CONFIDENCE_CAP = 0.3;
	static final int MAX_HYPOTHESES = 5;
	static final int MAX_STEPS = 8;
	static final int MAX_SHORT_TEXT = 300;
	static final int MAX_LONG_TEXT = 1_000;
	static final String APPROVAL_PREFIX = "[Requires human approval] ";

	private static final Pattern LABEL = Pattern.compile("[ENIR][1-9][0-9]?");
	private static final Pattern DESTRUCTIVE = Pattern.compile(
		"\\b(rm\\s+-rf|drop\\s+(table|database)|truncate\\s+table|delete\\s+from|kubectl\\s+delete|terminate|"
			+ "force[- ]push|wipe|purge|scale\\s+(to|down\\s+to)\\s+0|restart|roll\\s*back|rollback|failover|"
			+ "revoke|rotate)\\b",
		Pattern.CASE_INSENSITIVE);

	public GuardedDraft apply(AnalysisDraft draft, AnalysisContext context) {
		Set<String> knownLabels = Set.copyOf(context.labels());
		List<String> adjustments = new ArrayList<>();

		List<Hypothesis> hypotheses = new ArrayList<>();
		for (Hypothesis hypothesis : draft.hypotheses()) {
			if (hypothesis.statement().isBlank()) {
				adjustments.add("Dropped a hypothesis with an empty statement");
				continue;
			}
			List<String> citations = validCitations(hypothesis.citations(), knownLabels, adjustments);
			double confidence = clamp(hypothesis.confidence(), adjustments);
			if (citations.isEmpty() && confidence > UNCITED_CONFIDENCE_CAP) {
				adjustments.add(String.format(Locale.ROOT, "Capped confidence of uncited hypothesis '%s' at %.1f",
					truncate(hypothesis.statement(), 60), UNCITED_CONFIDENCE_CAP));
				confidence = UNCITED_CONFIDENCE_CAP;
			}
			hypotheses.add(new Hypothesis(
				truncate(hypothesis.statement(), MAX_SHORT_TEXT),
				confidence,
				truncate(hypothesis.rationale(), MAX_LONG_TEXT),
				citations));
		}
		if (hypotheses.isEmpty()) {
			throw new AnalysisGenerationException("The generator returned no usable hypotheses");
		}
		hypotheses.sort((left, right) -> Double.compare(right.confidence(), left.confidence()));
		if (hypotheses.size() > MAX_HYPOTHESES) {
			adjustments.add(String.format(Locale.ROOT, "Kept the %d most confident of %d hypotheses",
				MAX_HYPOTHESES, hypotheses.size()));
			hypotheses = hypotheses.subList(0, MAX_HYPOTHESES);
		}

		List<RecommendedStep> steps = new ArrayList<>();
		for (RecommendedStep step : draft.nextSteps()) {
			if (step.action().isBlank()) {
				continue;
			}
			if (steps.size() == MAX_STEPS) {
				adjustments.add(String.format(Locale.ROOT, "Kept the first %d recommended steps", MAX_STEPS));
				break;
			}
			String reason = truncate(step.reason(), MAX_LONG_TEXT);
			if (DESTRUCTIVE.matcher(step.action()).find() && !reason.startsWith(APPROVAL_PREFIX)) {
				reason = APPROVAL_PREFIX + reason;
			}
			steps.add(new RecommendedStep(
				truncate(step.action(), MAX_SHORT_TEXT),
				reason,
				validCitations(step.citations(), knownLabels, adjustments)));
		}

		String summary = draft.summary().isBlank()
			? String.format(Locale.ROOT, "%d hypothesis(es) generated for human review.", hypotheses.size())
			: truncate(draft.summary().strip(), MAX_LONG_TEXT);
		return new GuardedDraft(new AnalysisDraft(summary, List.copyOf(hypotheses), steps), adjustments);
	}

	private static List<String> validCitations(List<String> raw, Set<String> knownLabels, List<String> adjustments) {
		Set<String> valid = new LinkedHashSet<>();
		for (String citation : raw) {
			if (citation == null) {
				continue;
			}
			String normalized = citation.strip().replaceAll("^\\[|\\]$", "").toUpperCase(Locale.ROOT);
			if (LABEL.matcher(normalized).matches() && knownLabels.contains(normalized)) {
				valid.add(normalized);
			}
			else {
				adjustments.add("Removed citation '%s' that does not exist in the context".formatted(truncate(citation, 20)));
			}
		}
		return List.copyOf(valid);
	}

	private static double clamp(double confidence, List<String> adjustments) {
		if (Double.isNaN(confidence)) {
			adjustments.add("Replaced invalid confidence with 0");
			return 0.0;
		}
		if (confidence < 0.0 || confidence > 1.0) {
			adjustments.add(String.format(Locale.ROOT, "Clamped confidence %.2f into [0, 1]", confidence));
			return Math.max(0.0, Math.min(1.0, confidence));
		}
		return confidence;
	}

	static String truncate(String text, int max) {
		if (text == null) {
			return "";
		}
		return text.length() <= max ? text : text.substring(0, max - 1) + "…";
	}

}
