package com.opspilot.analysis;

import java.util.List;
import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Deterministic retrieval endpoints. They work without any AI provider and expose exactly the
 * context that AI analysis later builds on.
 */
@RestController
@RequestMapping("/api/v1/incidents/{incidentId}")
public class RetrievalController {

	private final SimilarIncidentService similarIncidents;
	private final RunbookRecommendationService runbookRecommendations;

	public RetrievalController(
			SimilarIncidentService similarIncidents,
			RunbookRecommendationService runbookRecommendations) {
		this.similarIncidents = similarIncidents;
		this.runbookRecommendations = runbookRecommendations;
	}

	@GetMapping("/similar")
	public List<SimilarIncidentResponse> similar(
			@PathVariable UUID incidentId,
			@RequestParam(defaultValue = "5") int limit) {
		validateLimit(limit, SimilarIncidentService.MAX_LIMIT);
		return similarIncidents.findSimilar(incidentId, limit).stream()
			.map(SimilarIncidentResponse::from)
			.toList();
	}

	@GetMapping("/runbook-recommendations")
	public List<RunbookRecommendationResponse> runbookRecommendations(
			@PathVariable UUID incidentId,
			@RequestParam(defaultValue = "5") int limit) {
		validateLimit(limit, RunbookRecommendationService.MAX_LIMIT);
		return runbookRecommendations.recommend(incidentId, limit).stream()
			.map(RunbookRecommendationResponse::from)
			.toList();
	}

	private static void validateLimit(int limit, int max) {
		if (limit < 1 || limit > max) {
			throw new InvalidAnalysisRequestException("limit must be between 1 and " + max);
		}
	}

}
