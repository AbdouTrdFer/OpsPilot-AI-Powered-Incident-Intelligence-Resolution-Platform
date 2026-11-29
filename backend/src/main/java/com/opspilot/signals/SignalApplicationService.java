package com.opspilot.signals;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.incident.IncidentStatus;
import com.opspilot.servicecatalog.MonitoredServiceRepository;
import org.springframework.stereotype.Service;

@Service
public class SignalApplicationService {

	private final IncidentApplicationService incidents;
	private final MonitoredServiceRepository services;
	private final Map<String, Receipt> replays = new ConcurrentHashMap<>();
	private final Map<String, UUID> active = new ConcurrentHashMap<>();
	private final Map<UUID, List<SignalEvent>> events = new ConcurrentHashMap<>();

	public SignalApplicationService(IncidentApplicationService incidents, MonitoredServiceRepository services) {
		this.incidents = incidents;
		this.services = services;
	}

	// A single lock makes the in-memory idempotency and deduplication update atomic.
	// Durable storage will replace these maps when the persistence milestone lands.
	public synchronized SignalResponse accept(String idempotencyKey, SignalRequest request) {
		Receipt previous = replays.get(idempotencyKey);
		if (previous != null) {
			if (!previous.request().equals(request)) {
				throw new IllegalArgumentException("Idempotency-Key was already used for a different signal");
			}
			return previous.response();
		}
		if (services.findById(request.serviceId()).isEmpty()) {
			throw new IllegalArgumentException("serviceId must reference an existing monitored service");
		}
		String key = request.serviceId() + ":" + request.dedupeKey();
		UUID incidentId = active.get(key);
		if (incidentId != null && incidents.get(incidentId).status() == IncidentStatus.RESOLVED) {
			active.remove(key);
			incidentId = null;
		}
		SignalResponse response;
		if (request.kind() == SignalKind.RECOVERY && incidentId == null) {
			response = new SignalResponse(null, "IGNORED");
		} else if (incidentId == null) {
			String title = request.summary().length() > 150 ? request.summary().substring(0, 150) : request.summary();
			Incident incident = incidents.create(request.serviceId(), title, request.summary(), IncidentSeverity.HIGH);
			incidentId = incident.id();
			active.put(key, incidentId);
			response = new SignalResponse(incidentId, "CREATED");
		} else {
			response = new SignalResponse(incidentId, "EVIDENCE_ADDED");
		}
		if (incidentId != null) {
			events.computeIfAbsent(incidentId, ignored -> new ArrayList<>())
				.add(new SignalEvent(incidentId, request.kind(), request.observedAt(), request.summary(), request.evidence()));
		}
		replays.put(idempotencyKey, new Receipt(request, response));
		return response;
	}

	public synchronized List<SignalEvent> events(UUID incidentId) {
		incidents.get(incidentId);
		return List.copyOf(events.getOrDefault(incidentId, List.of()));
	}

	private record Receipt(SignalRequest request, SignalResponse response) {
	}
}
