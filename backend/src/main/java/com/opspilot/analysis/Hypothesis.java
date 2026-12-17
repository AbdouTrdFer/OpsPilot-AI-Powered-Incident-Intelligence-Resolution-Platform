package com.opspilot.analysis;

import java.util.List;
import java.util.Objects;

/**
 * A candidate root cause. It is a hypothesis for an engineer to verify, never a conclusion.
 *
 * @param confidence the generator's estimate in {@code [0, 1]}
 * @param rationale why the evidence supports the hypothesis
 * @param citations context labels (for example {@code E2}, {@code I1}) that support it
 */
public record Hypothesis(String statement, double confidence, String rationale, List<String> citations) {

	public Hypothesis {
		Objects.requireNonNull(statement, "statement must not be null");
		rationale = rationale == null ? "" : rationale;
		citations = citations == null ? List.of() : List.copyOf(citations);
	}

}
