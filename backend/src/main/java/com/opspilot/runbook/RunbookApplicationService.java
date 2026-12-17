package com.opspilot.runbook;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.opspilot.servicecatalog.MonitoredServiceRepository;

import org.springframework.stereotype.Service;

@Service
public class RunbookApplicationService {

	private final RunbookRepository runbookRepository;
	private final MonitoredServiceRepository monitoredServiceRepository;

	public RunbookApplicationService(
			RunbookRepository runbookRepository,
			MonitoredServiceRepository monitoredServiceRepository) {
		this.runbookRepository = runbookRepository;
		this.monitoredServiceRepository = monitoredServiceRepository;
	}

	public Runbook create(RunbookRequest request) {
		validateService(request.serviceId());
		Instant now = Instant.now();
		return runbookRepository.save(new Runbook(
			UUID.randomUUID(),
			request.serviceId(),
			request.title().trim(),
			trimToNull(request.symptoms()),
			request.steps().trim(),
			request.tags(),
			now,
			now));
	}

	public Runbook get(UUID id) {
		return runbookRepository.findById(id).orElseThrow(() -> new RunbookNotFoundException(id));
	}

	/**
	 * Lists runbooks, optionally limited to those applicable to a service (including global
	 * runbooks) and/or carrying a tag.
	 */
	public List<Runbook> list(UUID serviceId, String tag) {
		String normalizedTag = tag == null || tag.isBlank() ? null : tag.trim().toLowerCase(Locale.ROOT);
		return runbookRepository.findAll().stream()
			.filter(runbook -> serviceId == null || runbook.appliesTo(serviceId))
			.filter(runbook -> normalizedTag == null || runbook.tags().contains(normalizedTag))
			.toList();
	}

	/** Every runbook that applies to the given service, including global runbooks. */
	public List<Runbook> applicableTo(UUID serviceId) {
		return list(serviceId, null);
	}

	public Runbook revise(UUID id, RunbookRequest request) {
		Runbook existing = get(id);
		return runbookRepository.save(existing.revise(
			request.title().trim(),
			trimToNull(request.symptoms()),
			request.steps().trim(),
			request.tags(),
			Instant.now()));
	}

	private void validateService(UUID serviceId) {
		if (serviceId != null && monitoredServiceRepository.findById(serviceId).isEmpty()) {
			throw new UnknownMonitoredServiceForRunbookException(serviceId);
		}
	}

	private static String trimToNull(String value) {
		return value == null || value.isBlank() ? null : value.trim();
	}

}
