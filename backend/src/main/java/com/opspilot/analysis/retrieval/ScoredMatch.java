package com.opspilot.analysis.retrieval;

import java.util.Objects;

/**
 * A retrieval result: the matched item and its cosine similarity score in {@code [0, 1]}.
 */
public record ScoredMatch<T>(T item, double score) {

	public ScoredMatch {
		Objects.requireNonNull(item, "item must not be null");
		if (score < 0.0 || score > 1.0 + 1e-9) {
			throw new IllegalArgumentException("score must be between 0 and 1");
		}
	}

}
