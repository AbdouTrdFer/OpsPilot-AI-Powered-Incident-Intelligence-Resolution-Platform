package com.opspilot.incident;

import java.time.Instant;
import java.util.UUID;

public record IncidentEventResponse(
		UUID id,
		IncidentEventType type,
		IncidentStatus previousStatus,
		IncidentStatus currentStatus,
		String summary,
		String actor,
		Instant occurredAt) {

	public static IncidentEventResponse from(IncidentEvent event) {
		return new IncidentEventResponse(
			event.id(),
			event.type(),
			event.previousStatus(),
			event.currentStatus(),
			event.summary(),
			event.actor(),
			event.occurredAt());
	}
}
