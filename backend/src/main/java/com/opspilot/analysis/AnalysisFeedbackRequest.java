package com.opspilot.analysis;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AnalysisFeedbackRequest(
		@NotNull(message = "verdict is required")
		FeedbackVerdict verdict,

		@Size(max = 1000, message = "comment must be at most 1000 characters")
		String comment) {
}
