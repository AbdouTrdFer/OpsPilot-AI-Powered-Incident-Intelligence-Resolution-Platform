package com.opspilot.signals;

import java.util.List;
import java.util.UUID;

import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.incident.IncidentStatus;
import com.opspilot.servicecatalog.MonitoredServiceRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SignalApplicationService {

	private final IncidentApplicationService incidents;
	private final MonitoredServiceRepository services;
	private final JdbcSignalRepository signals;

	public SignalApplicationService(IncidentApplicationService incidents, MonitoredServiceRepository services,
			JdbcSignalRepository signals) {
		this.incidents = incidents;
		this.services = services;
		this.signals = signals;
	}

	// Incident, active mapping, evidence and receipt commit together or all roll back.
	// A database lock protects retries even when multiple backend instances ingest.
	@Transactional(timeout = 15)
	public SignalResponse accept(String idempotencyKey, SignalRequest request) {
		signals.lockIngestion();
		JdbcSignalRepository.Receipt previous = signals.receipt(idempotencyKey).orElse(null);
		if (previous != null) {
			if (!signals.matches(previous, request)) {
				throw new IllegalArgumentException("Idempotency-Key was already used for a different signal");
			}
			return previous.response();
		}
		if (services.findById(request.serviceId()).isEmpty()) {
			throw new IllegalArgumentException("serviceId must reference an existing monitored service");
		}
		UUID incidentId = signals.activeIncident(request.serviceId(), request.dedupeKey()).orElse(null);
		if (incidentId != null && incidents.get(incidentId).status() == IncidentStatus.RESOLVED) {
			signals.removeActive(request.serviceId(), request.dedupeKey());
			incidentId = null;
		}
		SignalResponse response;
		if (request.kind() == SignalKind.RECOVERY && incidentId == null) {
			response = new SignalResponse(null, "IGNORED");
		} else if (incidentId == null) {
			String title = request.summary().length() > 150 ? request.summary().substring(0, 150) : request.summary();
			Incident incident = incidents.create(request.serviceId(), title, request.summary(), IncidentSeverity.HIGH);
			incidentId = incident.id();
			signals.addActive(request.serviceId(), request.dedupeKey(), incidentId);
			response = new SignalResponse(incidentId, "CREATED");
		} else {
			response = new SignalResponse(incidentId, "EVIDENCE_ADDED");
		}
		if (incidentId != null) {
			signals.append(incidentId, request);
		}
		signals.saveReceipt(idempotencyKey, request, response);
		return response;
	}

	@Transactional(readOnly = true)
	public List<SignalEvent> events(UUID incidentId) {
		incidents.get(incidentId);
		return signals.events(incidentId);
	}
}
