package com.opspilot.incident;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.opspilot.servicecatalog.MonitoredServiceRepository;

import org.springframework.stereotype.Service;

@Service
public class IncidentApplicationService {

	private final IncidentRepository incidentRepository;
	private final IncidentEventRepository incidentEventRepository;
	private final MonitoredServiceRepository monitoredServiceRepository;

	public IncidentApplicationService(
			IncidentRepository incidentRepository,
			IncidentEventRepository incidentEventRepository,
			MonitoredServiceRepository monitoredServiceRepository) {
		this.incidentRepository = incidentRepository;
		this.incidentEventRepository = incidentEventRepository;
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

		Incident saved = incidentRepository.save(incident);
		recordEvent(saved, IncidentEventType.CREATED, null, IncidentStatus.OPEN, "Incident created", createdAt);
		return saved;
	}

	public Incident get(UUID id) {
		return incidentRepository.findById(id)
			.orElseThrow(() -> new IncidentNotFoundException(id));
	}

	public List<Incident> list(
			UUID serviceId,
			IncidentStatus status,
			IncidentSeverity severity) {
		return incidentRepository.findAll().stream()
			.filter(incident -> serviceId == null || incident.serviceId().equals(serviceId))
			.filter(incident -> status == null || incident.status() == status)
			.filter(incident -> severity == null || incident.severity() == severity)
			.toList();
	}

	public Incident transitionStatus(UUID id, IncidentStatus targetStatus, String resolutionSummary) {
		Incident incident = get(id);
		Instant transitionTime = Instant.now();
		Incident updated = incident.transitionTo(targetStatus, resolutionSummary, transitionTime);
		Incident saved = incidentRepository.save(updated);
		String summary = targetStatus == IncidentStatus.RESOLVED
			? "Incident resolved: " + saved.resolutionSummary()
			: "Status changed to " + targetStatus;
		recordEvent(saved, IncidentEventType.STATUS_CHANGED, incident.status(), targetStatus, summary, transitionTime);
		return saved;
	}

	/**
	 * Appends a free-text investigation note to the incident timeline.
	 *
	 * <p>Notes are allowed in every status, including after resolution, so engineers can capture
	 * post-incident learning without reopening the incident.
	 */
	public IncidentEvent addNote(UUID incidentId, String note) {
		Incident incident = get(incidentId);
		return recordEvent(
			incident,
			IncidentEventType.NOTE_ADDED,
			incident.status(),
			incident.status(),
			note.trim(),
			Instant.now());
	}

	public List<IncidentEvent> listEvents(UUID incidentId) {
		get(incidentId);
		return incidentEventRepository.findByIncidentId(incidentId);
	}

	private IncidentEvent recordEvent(
			Incident incident,
			IncidentEventType type,
			IncidentStatus previousStatus,
			IncidentStatus currentStatus,
			String summary,
			Instant occurredAt) {
		return incidentEventRepository.save(new IncidentEvent(
			UUID.randomUUID(),
			incident.id(),
			type,
			previousStatus,
			currentStatus,
			summary,
			occurredAt));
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
