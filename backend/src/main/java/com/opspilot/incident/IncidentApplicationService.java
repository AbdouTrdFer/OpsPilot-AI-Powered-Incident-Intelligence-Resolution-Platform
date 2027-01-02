package com.opspilot.incident;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.opspilot.access.CurrentActor;
import com.opspilot.servicecatalog.MonitoredServiceRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Use cases of the incident lifecycle.
 *
 * <p>Every write runs in one transaction together with its timeline entry, so the audit history can
 * never disagree with the incident. Competing status changes are detected through
 * {@link Incident#version()}.
 */
@Service
@Transactional
public class IncidentApplicationService {

	private final IncidentRepository incidentRepository;
	private final IncidentEventRepository incidentEventRepository;
	private final MonitoredServiceRepository monitoredServiceRepository;
	private final EvidenceRepository evidenceRepository;
	private final CurrentActor currentActor;

	public IncidentApplicationService(
			IncidentRepository incidentRepository,
			IncidentEventRepository incidentEventRepository,
			MonitoredServiceRepository monitoredServiceRepository,
			EvidenceRepository evidenceRepository,
			CurrentActor currentActor) {
		this.incidentRepository = incidentRepository;
		this.evidenceRepository = evidenceRepository;
		this.incidentEventRepository = incidentEventRepository;
		this.monitoredServiceRepository = monitoredServiceRepository;
		this.currentActor = currentActor;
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

	@Transactional(readOnly = true)
	public Incident get(UUID id) {
		return incidentRepository.findById(id)
			.orElseThrow(() -> new IncidentNotFoundException(id));
	}

	/** Returns the zero-based page of matching incidents, newest first. */
	@Transactional(readOnly = true)
	public IncidentPage list(IncidentFilter filter, int page, int size) {
		return incidentRepository.findPage(filter, (long) page * size, size);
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

	/**
	 * Records operational evidence for an incident and notes it on the timeline.
	 */
	public Evidence addEvidence(UUID incidentId, EvidenceType type, String source, String content, Instant observedAt) {
		Incident incident = get(incidentId);
		Instant recordedAt = Instant.now();
		String normalizedSource = source == null || source.isBlank() ? null : source.trim();
		Evidence evidence = evidenceRepository.save(new Evidence(
			UUID.randomUUID(),
			incident.id(),
			type,
			normalizedSource,
			content.trim(),
			observedAt == null ? recordedAt : observedAt,
			recordedAt));
		String summary = "Evidence added: " + type
			+ (normalizedSource == null ? "" : " from " + normalizedSource);
		recordEvent(incident, IncidentEventType.EVIDENCE_ADDED, incident.status(), incident.status(), summary, recordedAt);
		return evidence;
	}

	@Transactional(readOnly = true)
	public List<Evidence> listEvidence(UUID incidentId) {
		get(incidentId);
		return evidenceRepository.findByIncidentId(incidentId);
	}

	/**
	 * Records activity from another module (such as AI analysis) on the incident timeline without
	 * changing the incident's status.
	 */
	public IncidentEvent recordActivity(UUID incidentId, IncidentEventType type, String summary) {
		if (type == IncidentEventType.CREATED || type == IncidentEventType.STATUS_CHANGED) {
			throw new IllegalArgumentException("lifecycle events are recorded by lifecycle operations only");
		}
		Incident incident = get(incidentId);
		return recordEvent(incident, type, incident.status(), incident.status(), summary, Instant.now());
	}

	@Transactional(readOnly = true)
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
			currentActor.name(),
			occurredAt));
	}

	private void validateServiceExists(UUID serviceId) {
		if (monitoredServiceRepository.findById(serviceId).isEmpty()) {
			throw new UnknownMonitoredServiceForIncidentException(serviceId);
		}
	}

	private String normalizeDescription(String description) {
		// Oracle stores an empty string as NULL; normalising here keeps responses consistent.
		return description == null || description.isBlank() ? null : description.trim();
	}

}
