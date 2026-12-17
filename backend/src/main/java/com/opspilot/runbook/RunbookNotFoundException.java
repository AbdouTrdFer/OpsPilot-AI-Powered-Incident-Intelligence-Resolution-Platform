package com.opspilot.runbook;

import java.util.UUID;

public class RunbookNotFoundException extends RuntimeException {

	private final UUID runbookId;

	public RunbookNotFoundException(UUID runbookId) {
		super("Runbook not found: " + runbookId);
		this.runbookId = runbookId;
	}

	public UUID getRunbookId() {
		return runbookId;
	}

}
