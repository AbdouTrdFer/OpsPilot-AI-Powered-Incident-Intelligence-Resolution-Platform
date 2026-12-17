package com.opspilot.analysis;

/**
 * Kind of context a generator may cite. The label prefix tells engineers (and the model) where a
 * citation points: {@code E} evidence, {@code N} timeline note, {@code I} similar incident,
 * {@code R} runbook.
 */
public enum SourceKind {

	EVIDENCE("E"),
	NOTE("N"),
	SIMILAR_INCIDENT("I"),
	RUNBOOK("R");

	private final String labelPrefix;

	SourceKind(String labelPrefix) {
		this.labelPrefix = labelPrefix;
	}

	public String label(int position) {
		return labelPrefix + position;
	}

}
