package com.opspilot.incident;

import java.util.UUID;

/** Optional criteria for listing incidents; a null field matches every incident. */
public record IncidentFilter(UUID serviceId, IncidentStatus status, IncidentSeverity severity) {
}
