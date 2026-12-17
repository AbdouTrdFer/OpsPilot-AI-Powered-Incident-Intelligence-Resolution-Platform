package com.opspilot.analysis;

import java.util.List;
import java.util.Objects;

/**
 * An investigation or mitigation step for a human to consider. OpsPilot never executes it.
 */
public record RecommendedStep(String action, String reason, List<String> citations) {

	public RecommendedStep {
		Objects.requireNonNull(action, "action must not be null");
		reason = reason == null ? "" : reason;
		citations = citations == null ? List.of() : List.copyOf(citations);
	}

}
