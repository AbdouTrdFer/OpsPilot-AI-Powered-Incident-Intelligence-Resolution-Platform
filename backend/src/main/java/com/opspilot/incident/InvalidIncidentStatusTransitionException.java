package com.opspilot.incident;

import java.util.UUID;

public class InvalidIncidentStatusTransitionException extends RuntimeException {

	private final UUID incidentId;
	private final IncidentStatus currentStatus;
	private final IncidentStatus targetStatus;

	public InvalidIncidentStatusTransitionException(
			UUID incidentId,
			IncidentStatus currentStatus,
			IncidentStatus targetStatus) {
		super("Invalid incident status transition from " + currentStatus + " to " + targetStatus);
		this.incidentId = incidentId;
		this.currentStatus = currentStatus;
		this.targetStatus = targetStatus;
	}

	public UUID getIncidentId() {
		return incidentId;
	}

	public IncidentStatus getCurrentStatus() {
		return currentStatus;
	}

	public IncidentStatus getTargetStatus() {
		return targetStatus;
	}
}
