package com.opspilot.analysis;

/**
 * How an analysis was produced.
 */
public enum AnalysisOutcome {

	/** The configured generator produced the analysis. */
	GENERATED,

	/** The configured generator failed or was unusable; the rule-based generator was used instead. */
	FALLBACK

}
