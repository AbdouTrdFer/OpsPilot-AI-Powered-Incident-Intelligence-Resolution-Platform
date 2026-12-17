package com.opspilot.analysis;

import java.time.Instant;
import java.util.Objects;

public record AnalysisFeedback(FeedbackVerdict verdict, String comment, Instant submittedAt) {

	public AnalysisFeedback {
		Objects.requireNonNull(verdict, "verdict must not be null");
		Objects.requireNonNull(submittedAt, "submittedAt must not be null");
	}

}
