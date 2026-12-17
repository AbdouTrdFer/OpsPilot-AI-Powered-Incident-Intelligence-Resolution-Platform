package com.opspilot.incident;

import java.time.Instant;
import java.util.UUID;

public record EvidenceResponse(
		UUID id,
		UUID incidentId,
		EvidenceType type,
		String source,
		String content,
		Instant observedAt,
		Instant recordedAt) {

	public static EvidenceResponse from(Evidence evidence) {
		return new EvidenceResponse(
			evidence.id(),
			evidence.incidentId(),
			evidence.type(),
			evidence.source(),
			evidence.content(),
			evidence.observedAt(),
			evidence.recordedAt());
	}

}
