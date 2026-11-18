package com.opspilot.incident;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.opspilot.servicecatalog.MonitoredServiceRepository;

import org.springframework.stereotype.Service;

@Service
public class IncidentApplicationService {

	private final IncidentRepository incidentRepository;
	private final MonitoredServiceRepository monitoredServiceRepository;

	public IncidentApplicationService(
			IncidentRepository incidentRepository,
			MonitoredServiceRepository monitoredServiceRepository) {
		this.incidentRepository = incidentRepository;
		this.monitoredServiceRepository = monitoredServiceRepository;
	}

	public Incident create(UUID serviceId, String title, String description, IncidentSeverity severity) {
		validateServiceExists(serviceId);
		Instant createdAt = Instant.now();

		Incident incident = new Incident(
			UUID.randomUUID(),
			serviceId,
			title.trim(),
			normalizeDescription(description),
			severity,
			IncidentStatus.OPEN,
			null,
			createdAt,
			createdAt,
			null);

		return incidentRepository.save(incident);
	}

	public Incident get(UUID id) {
		return incidentRepository.findById(id)
			.orElseThrow(() -> new IncidentNotFoundException(id));
	}

	public List<Incident> list() {
		return incidentRepository.findAll();
	}

	public Incident transitionStatus(UUID id, IncidentStatus targetStatus, String resolutionSummary) {
		Incident incident = get(id);
		Incident updated = incident.transitionTo(targetStatus, resolutionSummary, Instant.now());
		return incidentRepository.save(updated);
	}

	private void validateServiceExists(UUID serviceId) {
		if (monitoredServiceRepository.findById(serviceId).isEmpty()) {
			throw new UnknownMonitoredServiceForIncidentException(serviceId);
		}
	}

	private String normalizeDescription(String description) {
		if (description == null) {
			return null;
		}

		return description.trim();
	}

}
