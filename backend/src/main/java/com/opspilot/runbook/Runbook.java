package com.opspilot.runbook;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * An operational procedure engineers follow for a known failure mode.
 *
 * <p>A runbook may be scoped to one monitored service or, when {@code serviceId} is null, apply to
 * every service (for example "Kubernetes pod crash-looping"). Tags are normalised to lower case so
 * retrieval can match them reliably.
 *
 * @param symptoms how the failure presents; used for retrieval against incident descriptions
 * @param steps the procedure itself, usually Markdown
 * @param version number of the stored revision this value was read from, used to detect concurrent
 * revisions; {@link #NOT_STORED} for a runbook that has not been saved yet
 */
public record Runbook(
		UUID id,
		UUID serviceId,
		String title,
		String symptoms,
		String steps,
		List<String> tags,
		Instant createdAt,
		Instant updatedAt,
		long version) {

	public static final long NOT_STORED = 0;
	public static final int MAX_STEPS_LENGTH = 10_000;
	public static final int MAX_TAGS = 20;

	public Runbook {
		Objects.requireNonNull(id, "id must not be null");
		Objects.requireNonNull(title, "title must not be null");
		Objects.requireNonNull(steps, "steps must not be null");
		Objects.requireNonNull(createdAt, "createdAt must not be null");
		Objects.requireNonNull(updatedAt, "updatedAt must not be null");
		if (title.isBlank()) {
			throw new IllegalArgumentException("title must not be blank");
		}
		if (steps.isBlank()) {
			throw new IllegalArgumentException("steps must not be blank");
		}
		tags = normalizeTags(tags);
	}

	/** Creates a runbook that has not been stored yet. */
	public Runbook(
			UUID id,
			UUID serviceId,
			String title,
			String symptoms,
			String steps,
			List<String> tags,
			Instant createdAt,
			Instant updatedAt) {
		this(id, serviceId, title, symptoms, steps, tags, createdAt, updatedAt, NOT_STORED);
	}

	public boolean appliesTo(UUID candidateServiceId) {
		return serviceId == null || serviceId.equals(candidateServiceId);
	}

	public Runbook revise(String newTitle, String newSymptoms, String newSteps, List<String> newTags, Instant revisedAt) {
		return new Runbook(id, serviceId, newTitle, newSymptoms, newSteps, newTags, createdAt, revisedAt, version);
	}

	Runbook withVersion(long newVersion) {
		return new Runbook(id, serviceId, title, symptoms, steps, tags, createdAt, updatedAt, newVersion);
	}

	static List<String> normalizeTags(List<String> rawTags) {
		if (rawTags == null) {
			return List.of();
		}
		List<String> normalized = rawTags.stream()
			.filter(Objects::nonNull)
			.map(tag -> tag.trim().toLowerCase(Locale.ROOT))
			.filter(tag -> !tag.isEmpty())
			.distinct()
			.toList();
		if (normalized.size() > MAX_TAGS) {
			throw new IllegalArgumentException("a runbook may have at most " + MAX_TAGS + " tags");
		}
		return normalized;
	}

}
