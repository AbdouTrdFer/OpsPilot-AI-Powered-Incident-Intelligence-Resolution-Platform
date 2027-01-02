package com.opspilot.alerting;

import static com.opspilot.persistence.JdbcValues.text;
import static com.opspilot.persistence.JdbcValues.timestamp;
import static com.opspilot.persistence.JdbcValues.uuid;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** Remembers which incident an alert group belongs to and which alerts were processed. */
@Repository
public class AlertGroupRepository {

	private final JdbcTemplate jdbc;

	public AlertGroupRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	/**
	 * Locks the group until the current transaction ends, creating it on first use.
	 *
	 * @return the group's most recent incident, or empty if it never had one
	 */
	public Optional<UUID> lock(String correlationKey, UUID serviceId) {
		List<Optional<UUID>> group = selectForUpdate(correlationKey);
		if (group.isEmpty()) {
			try {
				jdbc.update("INSERT INTO alert_groups (correlation_key, service_id, created_at) VALUES (?, ?, ?)",
					correlationKey, text(serviceId), timestamp(Instant.now()));
			}
			catch (DuplicateKeyException exception) {
				// A simultaneous delivery created it first. The insert waited for that one to commit.
			}
			group = selectForUpdate(correlationKey);
		}
		return group.get(0);
	}

	public void assignIncident(String correlationKey, UUID incidentId) {
		jdbc.update("UPDATE alert_groups SET incident_id = ? WHERE correlation_key = ?", text(incidentId), correlationKey);
	}

	/** Returns the incident a processed alert went to, or empty if it was not processed yet. */
	public Optional<UUID> findReceipt(String receiptKey) {
		return jdbc.query("SELECT incident_id FROM alert_receipts WHERE receipt_key = ?",
			(row, number) -> uuid(row, "incident_id"), receiptKey).stream().findFirst();
	}

	public void saveReceipt(String receiptKey, String correlationKey, UUID incidentId) {
		jdbc.update("INSERT INTO alert_receipts (receipt_key, correlation_key, incident_id, received_at) VALUES (?, ?, ?, ?)",
			receiptKey, correlationKey, text(incidentId), timestamp(Instant.now()));
	}

	private List<Optional<UUID>> selectForUpdate(String correlationKey) {
		return jdbc.query("SELECT incident_id FROM alert_groups WHERE correlation_key = ? FOR UPDATE",
			(row, number) -> Optional.ofNullable(uuid(row, "incident_id")), correlationKey);
	}

}
