package com.opspilot.analysis;

/**
 * A generator could not produce a usable draft. The message is recorded as the fallback reason, so
 * it must be safe to show to users: no secrets, prompts, or raw provider payloads.
 */
public class AnalysisGenerationException extends RuntimeException {

	public AnalysisGenerationException(String safeReason) {
		super(safeReason);
	}

	public AnalysisGenerationException(String safeReason, Throwable cause) {
		super(safeReason, cause);
	}

}
