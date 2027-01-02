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
public class JdbcIncidentEventRepository implements IncidentEventRepository {

	private static final RowMapper<IncidentEvent> EVENT = (row, number) -> new IncidentEvent(
		uuid(row, "id"),
		uuid(row, "incident_id"),
		enumValue(row, "event_type", IncidentEventType.class),
		enumValue(row, "previous_status", IncidentStatus.class),
		enumValue(row, "current_status", IncidentStatus.class),
		row.getString("summary"),
		row.getString("actor"),
		instant(row, "occurred_at"));

	private final JdbcTemplate jdbc;

	public JdbcIncidentEventRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public IncidentEvent save(IncidentEvent event) {
		jdbc.update("""
			INSERT INTO incident_events (id, incident_id, event_type, previous_status, current_status,
				occurred_at, actor, summary)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?)
			""",
			text(event.id()), text(event.incidentId()), text(event.type()), text(event.previousStatus()),
			text(event.currentStatus()), timestamp(event.occurredAt()), event.actor(), event.summary());
		return event;
	}

	@Override
	public List<IncidentEvent> findByIncidentId(UUID incidentId) {
		return jdbc.query("SELECT * FROM incident_events WHERE incident_id = ? ORDER BY occurred_at, entry_no",
			EVENT, text(incidentId));
	}

}
