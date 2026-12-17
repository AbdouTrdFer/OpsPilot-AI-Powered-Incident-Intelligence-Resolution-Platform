package com.opspilot.runbook;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record RunbookResponse(
		UUID id,
		UUID serviceId,
		String title,
		String symptoms,
		String steps,
		List<String> tags,
		Instant createdAt,
		Instant updatedAt) {

	public static RunbookResponse from(Runbook runbook) {
		return new RunbookResponse(
			runbook.id(),
			runbook.serviceId(),
			runbook.title(),
			runbook.symptoms(),
			runbook.steps(),
			runbook.tags(),
			runbook.createdAt(),
			runbook.updatedAt());
	}

}
