package com.opspilot.analysis;

import java.util.Objects;

public record GenerationResult(AnalysisDraft draft, TokenUsage tokenUsage) {

	public GenerationResult {
		Objects.requireNonNull(draft, "draft must not be null");
		tokenUsage = tokenUsage == null ? TokenUsage.NONE : tokenUsage;
	}

}
