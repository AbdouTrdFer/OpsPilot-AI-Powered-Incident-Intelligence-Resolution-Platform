package com.opspilot.analysis;

import java.time.Instant;
import java.util.UUID;

import com.opspilot.incident.IncidentSeverity;

public record SimilarIncidentResponse(
		UUID incidentId,
		UUID serviceId,
		String title,
		IncidentSeverity severity,
		String resolutionSummary,
		Instant resolvedAt,
		boolean sameService,
		double score) {

	public static SimilarIncidentResponse from(SimilarIncident match) {
		return new SimilarIncidentResponse(
			match.incident().id(),
			match.incident().serviceId(),
			match.incident().title(),
			match.incident().severity(),
			match.incident().resolutionSummary(),
			match.incident().resolvedAt(),
			match.sameService(),
			round(match.score()));
	}

	static double round(double score) {
		return Math.round(score * 1000.0) / 1000.0;
	}

}
