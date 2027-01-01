package com.opspilot.servicecatalog;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Fast stand-in for the JDBC repository in unit tests that need no database. */
public class InMemoryMonitoredServiceRepository implements MonitoredServiceRepository {

	private final ConcurrentMap<UUID, MonitoredService> services = new ConcurrentHashMap<>();

	@Override
	public MonitoredService save(MonitoredService monitoredService) {
		services.put(monitoredService.id(), monitoredService);
		return monitoredService;
	}

	@Override
	public Optional<MonitoredService> findById(UUID id) {
		return Optional.ofNullable(services.get(id));
	}

	@Override
	public Optional<MonitoredService> findByName(String name) {
		return services.values().stream()
			.filter(service -> service.name().equalsIgnoreCase(name))
			.min(Comparator.comparing(MonitoredService::createdAt));
	}

	@Override
	public List<MonitoredService> findAll() {
		return services.values().stream()
			.sorted(Comparator.comparing(MonitoredService::name, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(MonitoredService::createdAt))
			.toList();
	}

}
