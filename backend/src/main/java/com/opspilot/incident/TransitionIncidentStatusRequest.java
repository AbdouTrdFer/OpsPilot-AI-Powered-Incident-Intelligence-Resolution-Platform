package com.opspilot.incident;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TransitionIncidentStatusRequest(
		@NotNull(message = "status is required")
		IncidentStatus status,

		@Size(max = 4000, message = "resolutionSummary must be at most 4000 characters")
		String resolutionSummary) {
}
