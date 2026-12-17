package com.opspilot.analysis;

import java.util.Objects;

/**
 * Output of one generator call.
 *
 * @param servedModel the model that actually produced the draft when the provider reports it (for
 * example after a server-side fallback), otherwise {@code null}
 */
public record GenerationResult(AnalysisDraft draft, TokenUsage tokenUsage, String servedModel) {

	public GenerationResult {
		Objects.requireNonNull(draft, "draft must not be null");
		tokenUsage = tokenUsage == null ? TokenUsage.NONE : tokenUsage;
	}

	public GenerationResult(AnalysisDraft draft, TokenUsage tokenUsage) {
		this(draft, tokenUsage, null);
	}

}
