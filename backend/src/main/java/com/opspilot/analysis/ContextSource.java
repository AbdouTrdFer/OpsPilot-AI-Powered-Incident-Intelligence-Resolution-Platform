package com.opspilot.analysis;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One citable item in an analysis context.
 *
 * @param label short citation label such as {@code E1}, unique within one context
 * @param referenceId identifier of the underlying evidence, event, incident, or runbook
 * @param title short human-readable heading
 * @param content bounded text shown to the generator
 * @param timestamp when the item was observed or resolved, if known
 * @param score retrieval score for similar incidents and runbooks, otherwise null
 */
public record ContextSource(
		String label,
		SourceKind kind,
		UUID referenceId,
		String title,
		String content,
		Instant timestamp,
		Double score) {

	public ContextSource {
		Objects.requireNonNull(label, "label must not be null");
		Objects.requireNonNull(kind, "kind must not be null");
		Objects.requireNonNull(referenceId, "referenceId must not be null");
		Objects.requireNonNull(title, "title must not be null");
		Objects.requireNonNull(content, "content must not be null");
	}

}
