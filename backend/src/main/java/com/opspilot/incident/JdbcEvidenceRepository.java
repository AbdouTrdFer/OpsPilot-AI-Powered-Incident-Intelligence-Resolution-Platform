package com.opspilot.incident;

import static com.opspilot.persistence.JdbcValues.enumValue;
import static com.opspilot.persistence.JdbcValues.instant;
import static com.opspilot.persistence.JdbcValues.text;
import static com.opspilot.persistence.JdbcValues.timestamp;
import static com.opspilot.persistence.JdbcValues.uuid;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcEvidenceRepository implements EvidenceRepository {

	private static final RowMapper<Evidence> EVIDENCE = (row, number) -> new Evidence(
		uuid(row, "id"),
		uuid(row, "incident_id"),
		enumValue(row, "evidence_type", EvidenceType.class),
		row.getString("source"),
		row.getString("content"),
		instant(row, "observed_at"),
		instant(row, "recorded_at"));

	private final JdbcTemplate jdbc;

	public JdbcEvidenceRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Evidence save(Evidence evidence) {
		jdbc.update("""
			INSERT INTO incident_evidence (id, incident_id, evidence_type, source, observed_at, recorded_at, content)
			VALUES (?, ?, ?, ?, ?, ?, ?)
			""",
			text(evidence.id()), text(evidence.incidentId()), text(evidence.type()), evidence.source(),
			timestamp(evidence.observedAt()), timestamp(evidence.recordedAt()), evidence.content());
		return evidence;
	}

	@Override
	public List<Evidence> findByIncidentId(UUID incidentId) {
		return jdbc.query("""
			SELECT * FROM incident_evidence WHERE incident_id = ? ORDER BY observed_at, recorded_at, id
			""", EVIDENCE, text(incidentId));
	}

}
