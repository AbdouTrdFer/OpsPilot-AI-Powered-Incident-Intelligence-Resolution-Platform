package com.opspilot.analysis;

import java.util.UUID;

/**
 * Audit snapshot of a context item that was offered to the generator. Content is not copied so the
 * analysis record stays small; the reference identifier points to the original record.
 */
public record CitedSource(String label, SourceKind kind, UUID referenceId, String title, Double score) {

	public static CitedSource from(ContextSource source) {
		return new CitedSource(source.label(), source.kind(), source.referenceId(), source.title(), source.score());
	}

}
