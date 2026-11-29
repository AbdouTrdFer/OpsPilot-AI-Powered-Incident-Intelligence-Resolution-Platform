package com.opspilot.signals;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record SignalRequest(
	@NotNull UUID serviceId,
	@NotBlank @Size(max = 80) String source,
	@NotNull SignalKind kind,
	@NotBlank @Size(max = 150) String dedupeKey,
	@NotNull Instant observedAt,
	@NotBlank @Size(max = 500) String summary,
	Map<String, Object> evidence) {
}
