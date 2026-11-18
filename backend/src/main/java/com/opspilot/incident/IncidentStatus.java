package com.opspilot.incident;

public enum IncidentStatus {

	OPEN,
	INVESTIGATING,
	RESOLVED;

	public boolean canTransitionTo(IncidentStatus targetStatus) {
		return switch (this) {
			case OPEN -> targetStatus == INVESTIGATING;
			case INVESTIGATING -> targetStatus == RESOLVED;
			case RESOLVED -> false;
		};
	}

}
