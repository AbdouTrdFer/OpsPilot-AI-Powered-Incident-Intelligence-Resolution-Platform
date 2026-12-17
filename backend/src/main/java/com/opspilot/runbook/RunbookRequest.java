package com.opspilot.runbook;

import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Request body used to create or fully revise a runbook. */
public record RunbookRequest(
		UUID serviceId,

		@NotBlank(message = "title is required")
		@Size(max = 150, message = "title must be at most 150 characters")
		String title,

		@Size(max = 2000, message = "symptoms must be at most 2000 characters")
		String symptoms,

		@NotBlank(message = "steps is required")
		@Size(max = Runbook.MAX_STEPS_LENGTH, message = "steps must be at most 10000 characters")
		String steps,

		@Size(max = Runbook.MAX_TAGS, message = "tags must contain at most 20 entries")
		List<@Size(max = 40, message = "each tag must be at most 40 characters") String> tags) {
}
