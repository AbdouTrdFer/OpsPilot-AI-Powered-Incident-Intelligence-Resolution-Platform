package com.opspilot.signals;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

public record SignalEvent(UUID incidentId, SignalKind kind, Instant observedAt, String summary,
		Map<String, Object> evidence) {
}
