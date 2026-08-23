package com.opspilot.incident;

import java.util.UUID;

public class UnknownMonitoredServiceForIncidentException extends RuntimeException {

	private final UUID serviceId;

	public UnknownMonitoredServiceForIncidentException(UUID serviceId) {
		super("Unknown monitored service for incident: " + serviceId);
		this.serviceId = serviceId;
	}

	public UUID getServiceId() {
		return serviceId;
	}

}
