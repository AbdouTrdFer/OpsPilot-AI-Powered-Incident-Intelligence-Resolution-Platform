package com.opspilot.incident;

import java.util.UUID;

public class MissingResolutionSummaryException extends RuntimeException {

	private final UUID incidentId;

	public MissingResolutionSummaryException(UUID incidentId) {
		super("Resolution summary is required for incident " + incidentId);
		this.incidentId = incidentId;
	}

	public UUID getIncidentId() {
		return incidentId;
	}
}
