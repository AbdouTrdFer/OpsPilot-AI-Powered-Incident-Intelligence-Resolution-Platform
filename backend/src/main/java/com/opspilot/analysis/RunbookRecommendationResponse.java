package com.opspilot.analysis;

import java.util.List;
import java.util.UUID;

public record RunbookRecommendationResponse(
		UUID runbookId,
		UUID serviceId,
		String title,
		String symptoms,
		List<String> tags,
		double score) {

	public static RunbookRecommendationResponse from(RunbookRecommendation recommendation) {
		return new RunbookRecommendationResponse(
			recommendation.runbook().id(),
			recommendation.runbook().serviceId(),
			recommendation.runbook().title(),
			recommendation.runbook().symptoms(),
			recommendation.runbook().tags(),
			SimilarIncidentResponse.round(recommendation.score()));
	}

}
