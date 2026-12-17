package com.opspilot.analysis;

/**
 * Which generator new analyses will use. Lets clients show whether AI assistance is active without
 * exposing configuration details such as credentials or endpoints.
 */
public record AnalysisStatusResponse(
		String provider,
		String model,
		String promptVersion,
		boolean aiEnabled,
		String fallbackProvider) {
}
