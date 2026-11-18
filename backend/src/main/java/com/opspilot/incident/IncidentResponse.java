package com.opspilot.incident;

import java.time.Instant;
import java.util.UUID;

public record IncidentResponse(
		UUID id,
		UUID serviceId,
		String title,
		String description,
		IncidentSeverity severity,
		IncidentStatus status,
		String resolutionSummary,
		Instant createdAt,
		Instant updatedAt,
		Instant resolvedAt) {

	public static IncidentResponse from(Incident incident) {
		return new IncidentResponse(
			incident.id(),
			incident.serviceId(),
			incident.title(),
			incident.description(),
			incident.severity(),
			incident.status(),
			incident.resolutionSummary(),
			incident.createdAt(),
			incident.updatedAt(),
			incident.resolvedAt());
	}

}
