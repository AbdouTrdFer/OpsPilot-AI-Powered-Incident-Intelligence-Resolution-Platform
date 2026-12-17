package com.opspilot.analysis.llm;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;

/**
 * JSON shape the model must return. The SDK derives a JSON schema from these records and the API
 * constrains generation to it (structured outputs), so responses parse reliably.
 */
record LlmAnalysisOutput(
		@JsonPropertyDescription("At most three sentences summarising the most likely explanation and the confidence in it")
		String summary,

		@JsonPropertyDescription("Root-cause hypotheses ordered from most to least likely; at most five")
		List<LlmHypothesis> hypotheses,

		@JsonPropertyDescription("Recommended next investigation steps, read-only checks first; at most eight")
		List<LlmStep> nextSteps) {

	record LlmHypothesis(
			@JsonPropertyDescription("One-sentence candidate root cause")
			String statement,

			@JsonPropertyDescription("Calibrated probability between 0 and 1 that this is the main root cause")
			double confidence,

			@JsonPropertyDescription("Why the cited sources support this hypothesis, and what would contradict it")
			String rationale,

			@JsonPropertyDescription("Labels of supporting sources, for example E1 or I2; only labels listed in the input")
			List<String> citations) {
	}

	record LlmStep(
			@JsonPropertyDescription("The concrete action an engineer should take")
			String action,

			@JsonPropertyDescription("What the step confirms or rules out; say if it changes production and needs approval")
			String reason,

			@JsonPropertyDescription("Labels of sources that motivate the step")
			List<String> citations) {
	}

}
