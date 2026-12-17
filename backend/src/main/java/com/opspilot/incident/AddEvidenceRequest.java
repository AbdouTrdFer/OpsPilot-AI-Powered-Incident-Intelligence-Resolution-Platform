package com.opspilot.incident;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

public record AddEvidenceRequest(
		@NotNull(message = "type is required")
		EvidenceType type,

		@Size(max = 100, message = "source must be at most 100 characters")
		String source,

		@NotBlank(message = "content is required")
		@Size(max = Evidence.MAX_CONTENT_LENGTH, message = "content must be at most 4000 characters")
		String content,

		@PastOrPresent(message = "observedAt must not be in the future")
		Instant observedAt) {
}
