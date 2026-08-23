package com.opspilot.incident;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record Incident(
		UUID id,
		UUID serviceId,
		String title,
		String description,
		IncidentSeverity severity,
		IncidentStatus status,
		Instant createdAt) {

	public Incident {
		Objects.requireNonNull(id, "id must not be null");
		Objects.requireNonNull(serviceId, "serviceId must not be null");
		Objects.requireNonNull(title, "title must not be null");
		Objects.requireNonNull(severity, "severity must not be null");
		Objects.requireNonNull(status, "status must not be null");
		Objects.requireNonNull(createdAt, "createdAt must not be null");
	}

}
