package com.opspilot.incident;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record IncidentEvent(
		UUID id,
		UUID incidentId,
		IncidentEventType type,
		IncidentStatus previousStatus,
		IncidentStatus currentStatus,
		String summary,
		Instant occurredAt) {

	public IncidentEvent {
		Objects.requireNonNull(id, "id must not be null");
		Objects.requireNonNull(incidentId, "incidentId must not be null");
		Objects.requireNonNull(type, "type must not be null");
		Objects.requireNonNull(currentStatus, "currentStatus must not be null");
		Objects.requireNonNull(summary, "summary must not be null");
		Objects.requireNonNull(occurredAt, "occurredAt must not be null");
	}
}
