package com.opspilot.analysis;

import java.util.UUID;

public class AnalysisNotFoundException extends RuntimeException {

	private final UUID analysisId;

	public AnalysisNotFoundException(UUID analysisId) {
		super("Analysis not found: " + analysisId);
		this.analysisId = analysisId;
	}

	public UUID getAnalysisId() {
		return analysisId;
	}

}
