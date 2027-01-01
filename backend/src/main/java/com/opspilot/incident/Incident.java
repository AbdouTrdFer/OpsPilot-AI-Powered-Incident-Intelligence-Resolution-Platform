package com.opspilot.incident;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * An incident and its lifecycle state.
 *
 * @param version number of the stored revision this value was read from, used to detect concurrent
 * updates; {@link #NOT_STORED} for an incident that has not been saved yet
 */
public record Incident(
		UUID id,
		UUID serviceId,
		String title,
		String description,
		IncidentSeverity severity,
		IncidentStatus status,
		String resolutionSummary,
		Instant createdAt,
		Instant updatedAt,
		Instant resolvedAt,
		long version) {

	public static final long NOT_STORED = 0;

	/** Creates an incident that has not been stored yet. */
	public Incident(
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
		this(id, serviceId, title, description, severity, status, resolutionSummary, createdAt, updatedAt, resolvedAt,
			NOT_STORED);
	}

	public Incident {
		Objects.requireNonNull(id, "id must not be null");
		Objects.requireNonNull(serviceId, "serviceId must not be null");
		Objects.requireNonNull(title, "title must not be null");
		Objects.requireNonNull(severity, "severity must not be null");
		Objects.requireNonNull(status, "status must not be null");
		Objects.requireNonNull(createdAt, "createdAt must not be null");
		Objects.requireNonNull(updatedAt, "updatedAt must not be null");
	}

	public Incident transitionTo(IncidentStatus targetStatus, String resolutionSummary, Instant transitionTime) {
		Objects.requireNonNull(targetStatus, "targetStatus must not be null");
		Objects.requireNonNull(transitionTime, "transitionTime must not be null");

		if (!status.canTransitionTo(targetStatus)) {
			throw new InvalidIncidentStatusTransitionException(id, status, targetStatus);
		}
		if (targetStatus == IncidentStatus.RESOLVED
				&& (resolutionSummary == null || resolutionSummary.isBlank())) {
			throw new MissingResolutionSummaryException(id);
		}

		String normalizedSummary = targetStatus == IncidentStatus.RESOLVED
			? resolutionSummary.trim()
			: null;
		Instant newResolvedAt = targetStatus == IncidentStatus.RESOLVED ? transitionTime : null;

		return new Incident(
			id,
			serviceId,
			title,
			description,
			severity,
			targetStatus,
			normalizedSummary,
			createdAt,
			transitionTime,
			newResolvedAt,
			version);
	}

	Incident withVersion(long newVersion) {
		return new Incident(id, serviceId, title, description, severity, status, resolutionSummary, createdAt,
			updatedAt, resolvedAt, newVersion);
	}

}
