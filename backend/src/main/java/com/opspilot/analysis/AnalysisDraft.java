package com.opspilot.analysis;

import java.util.List;
import java.util.Objects;

/**
 * Raw output of a hypothesis generator before guardrails are applied.
 */
public record AnalysisDraft(String summary, List<Hypothesis> hypotheses, List<RecommendedStep> nextSteps) {

	public AnalysisDraft {
		Objects.requireNonNull(summary, "summary must not be null");
		hypotheses = hypotheses == null ? List.of() : List.copyOf(hypotheses);
		nextSteps = nextSteps == null ? List.of() : List.copyOf(nextSteps);
	}

}
