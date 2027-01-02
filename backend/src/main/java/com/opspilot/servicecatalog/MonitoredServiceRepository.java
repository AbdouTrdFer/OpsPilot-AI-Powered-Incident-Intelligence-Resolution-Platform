package com.opspilot.servicecatalog;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MonitoredServiceRepository {

	MonitoredService save(MonitoredService monitoredService);

	Optional<MonitoredService> findById(UUID id);

	/** Finds a service by name, ignoring case. If several share the name, the oldest is returned. */
	Optional<MonitoredService> findByName(String name);

	List<MonitoredService> findAll();

}
