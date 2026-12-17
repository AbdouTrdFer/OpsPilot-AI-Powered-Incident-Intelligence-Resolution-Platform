package com.opspilot.analysis;

import java.util.List;

/**
 * A draft after guardrails, with a human-readable list of every adjustment that was made.
 */
public record GuardedDraft(AnalysisDraft draft, List<String> adjustments) {

	public GuardedDraft {
		adjustments = List.copyOf(adjustments);
	}

}
