package com.opspilot.incident;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AddIncidentNoteRequest(
		@NotBlank(message = "note is required")
		@Size(max = 2000, message = "note must be at most 2000 characters")
		String note) {
}
