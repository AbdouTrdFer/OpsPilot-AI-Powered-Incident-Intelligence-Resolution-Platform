package com.opspilot.servicecatalog;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class MonitoredServiceApplicationService {

	private final MonitoredServiceRepository repository;

	public MonitoredServiceApplicationService(MonitoredServiceRepository repository) {
		this.repository = repository;
	}

	public MonitoredService register(String name, String description) {
		MonitoredService monitoredService = new MonitoredService(
			UUID.randomUUID(),
			name.trim(),
			normalizeDescription(description),
			Instant.now());

		return repository.save(monitoredService);
	}

	public MonitoredService get(UUID id) {
		return repository.findById(id)
			.orElseThrow(() -> new MonitoredServiceNotFoundException(id));
	}

	public List<MonitoredService> list() {
		return repository.findAll();
	}

	private String normalizeDescription(String description) {
		// Oracle stores an empty string as NULL; normalising here keeps responses consistent.
		return description == null || description.isBlank() ? null : description.trim();
	}

}
