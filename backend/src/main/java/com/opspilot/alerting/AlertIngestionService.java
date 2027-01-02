package com.opspilot.alerting;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.opspilot.alerting.AlertNotification.Alert;
import com.opspilot.incident.EvidenceType;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.incident.IncidentStatus;
import com.opspilot.servicecatalog.MonitoredService;
import com.opspilot.servicecatalog.MonitoredServiceRepository;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Turns alert notifications into incidents and evidence.
 *
 * <p>Senders repeat notifications on purpose: on a timer, after an error and, in highly available
 * setups, from several instances at once. Processing is therefore idempotent. Alerts of one group and
 * service share one incident while it is active, and each state of an alert is recorded once.
 *
 * <p>An alert that stops firing never resolves the incident. Only a person can say what fixed it, and
 * that summary is what later analyses learn from.
 */
@Service
public class AlertIngestionService {

	static final String SOURCE = "alertmanager";

	private static final Logger log = LoggerFactory.getLogger(AlertIngestionService.class);

	private final IncidentApplicationService incidents;
	private final MonitoredServiceRepository services;
	private final AlertGroupRepository groups;
	private final TransactionOperations transactions;
	private final MeterRegistry meters;

	public AlertIngestionService(
			IncidentApplicationService incidents,
			MonitoredServiceRepository services,
			AlertGroupRepository groups,
			TransactionOperations transactions,
			MeterRegistry meters) {
		this.incidents = incidents;
		this.services = services;
		this.groups = groups;
		this.transactions = transactions;
		this.meters = meters;
	}

	/**
	 * Processes a notification and reports what happened to each alert, in order.
	 *
	 * <p>Each service's alerts commit in their own transaction. If a later one fails, the sender
	 * retries the whole notification and the committed ones are recognised as duplicates.
	 */
	public List<AlertResult> ingest(AlertNotification notification) {
		List<Alert> alerts = notification.alerts();
		AlertResult[] results = new AlertResult[alerts.size()];
		Map<UUID, List<Integer>> positionsByService = new LinkedHashMap<>();
		for (int i = 0; i < results.length; i++) {
			Optional<MonitoredService> service = findService(alerts.get(i));
			if (service.isPresent()) {
				positionsByService.computeIfAbsent(service.get().id(), id -> new ArrayList<>()).add(i);
			}
			else {
				results[i] = result(alerts.get(i), AlertOutcome.UNKNOWN_SERVICE, null);
			}
		}

		positionsByService.forEach((serviceId, positions) -> {
			List<AlertResult> processed = transactions.execute(transaction ->
				process(notification.groupKey(), serviceId, positions.stream().map(alerts::get).toList()));
			for (int i = 0; i < positions.size(); i++) {
				results[positions.get(i)] = processed.get(i);
			}
		});

		for (AlertResult result : results) {
			Counter.builder("opspilot.alerts.received")
				.description("Alerts received through the webhook by outcome")
				.tag("outcome", result.outcome().name().toLowerCase(Locale.ROOT))
				.register(meters)
				.increment();
		}
		return Arrays.asList(results);
	}

	private List<AlertResult> process(String groupKey, UUID serviceId, List<Alert> alerts) {
		String correlationKey = hash(groupKey, serviceId.toString());
		// From here on, no other delivery for this group and service can run at the same time.
		Incident incident = groups.lock(correlationKey, serviceId).map(incidents::get).orElse(null);

		List<Alert> newlyFiring = alerts.stream()
			.filter(alert -> alert.firing() && groups.findReceipt(receiptKey(correlationKey, alert, "firing")).isEmpty())
			.toList();
		boolean created = false;
		if (!newlyFiring.isEmpty() && (incident == null || incident.status() == IncidentStatus.RESOLVED)) {
			Alert mostSevere = newlyFiring.stream().max(Comparator.comparing(AlertText::severity)).orElseThrow();
			incident = incidents.create(serviceId, AlertText.title(newlyFiring, mostSevere),
				AlertText.description(mostSevere), AlertText.severity(mostSevere));
			groups.assignIncident(correlationKey, incident.id());
			created = true;
		}

		List<AlertResult> results = new ArrayList<>();
		for (Alert alert : alerts) {
			String receiptKey = receiptKey(correlationKey, alert, alert.status());
			Optional<UUID> processedFor = groups.findReceipt(receiptKey);
			if (processedFor.isPresent()) {
				results.add(result(alert, AlertOutcome.DUPLICATE, processedFor.get()));
				continue;
			}
			// A resolution belongs to the incident its alert opened or joined, which may not be the latest one.
			UUID target = alert.firing()
				? incident.id()
				: groups.findReceipt(receiptKey(correlationKey, alert, "firing")).orElse(null);
			if (target == null) {
				results.add(result(alert, AlertOutcome.IGNORED, null));
				continue;
			}
			incidents.addEvidence(target, EvidenceType.ALERT, SOURCE, AlertText.evidence(alert), AlertText.observedAt(alert));
			groups.saveReceipt(receiptKey, correlationKey, target);
			results.add(result(alert,
				created && alert.firing() ? AlertOutcome.INCIDENT_CREATED : AlertOutcome.EVIDENCE_ADDED, target));
		}
		return results;
	}

	private Optional<MonitoredService> findService(Alert alert) {
		String name = alert.labels().get("service");
		Optional<MonitoredService> service = name == null || name.isBlank()
			? Optional.empty()
			: services.findByName(name.trim());
		if (service.isEmpty()) {
			// Quote-free and shortened: the label comes from outside and must not forge log lines.
			log.warn("Alert dropped: no registered service matches its service label '{}'",
				name == null ? "" : AlertText.truncate(name.replaceAll("[\\p{Cntrl}']", " "), 100));
		}
		return service;
	}

	private static AlertResult result(Alert alert, AlertOutcome outcome, UUID incidentId) {
		return new AlertResult(alert.fingerprint(), alert.status(), outcome, incidentId);
	}

	private static String receiptKey(String correlationKey, Alert alert, String status) {
		return hash(correlationKey, alert.fingerprint(), alert.startsAt().toString(), status);
	}

	/** Group keys have no length limit, so fixed-length hashes serve as database keys. */
	private static String hash(String... parts) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
				.digest(String.join("\u0000", parts).getBytes(StandardCharsets.UTF_8)));
		}
		catch (NoSuchAlgorithmException exception) {
			throw new IllegalStateException("SHA-256 is required by every Java platform", exception);
		}
	}

}
