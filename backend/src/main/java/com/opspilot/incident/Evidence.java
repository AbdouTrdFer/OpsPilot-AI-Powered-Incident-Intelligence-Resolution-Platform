package com.opspilot.incident;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A piece of operational evidence captured for an incident.
 *
 * <p>Evidence is immutable once recorded. Its identifier is stable so that AI-generated hypotheses
 * can cite exactly which evidence supported them.
 *
 * @param source free-text origin such as {@code grafana}, {@code kubectl}, or {@code ci-pipeline}
 * @param content the captured excerpt, value, or description
 * @param observedAt when the signal occurred in the monitored system
 * @param recordedAt when OpsPilot received the evidence
 */
public record Evidence(
		UUID id,
		UUID incidentId,
		EvidenceType type,
		String source,
		String content,
		Instant observedAt,
		Instant recordedAt) {

	public static final int MAX_CONTENT_LENGTH = 4000;

	public Evidence {
		Objects.requireNonNull(id, "id must not be null");
		Objects.requireNonNull(incidentId, "incidentId must not be null");
		Objects.requireNonNull(type, "type must not be null");
		Objects.requireNonNull(content, "content must not be null");
		Objects.requireNonNull(observedAt, "observedAt must not be null");
		Objects.requireNonNull(recordedAt, "recordedAt must not be null");
		if (content.isBlank()) {
			throw new IllegalArgumentException("content must not be blank");
		}
		if (content.length() > MAX_CONTENT_LENGTH) {
			throw new IllegalArgumentException("content must be at most " + MAX_CONTENT_LENGTH + " characters");
		}
	}

}
