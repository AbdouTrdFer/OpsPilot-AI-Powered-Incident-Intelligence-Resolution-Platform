package com.opspilot.runbook;

import java.util.UUID;

public class UnknownMonitoredServiceForRunbookException extends RuntimeException {

	private final UUID serviceId;

	public UnknownMonitoredServiceForRunbookException(UUID serviceId) {
		super("Unknown monitored service: " + serviceId);
		this.serviceId = serviceId;
	}

	public UUID getServiceId() {
		return serviceId;
	}

}
