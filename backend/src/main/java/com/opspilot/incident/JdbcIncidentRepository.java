package com.opspilot.incident;

import static com.opspilot.persistence.JdbcValues.enumValue;
import static com.opspilot.persistence.JdbcValues.instant;
import static com.opspilot.persistence.JdbcValues.text;
import static com.opspilot.persistence.JdbcValues.timestamp;
import static com.opspilot.persistence.JdbcValues.uuid;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.opspilot.persistence.ConcurrentUpdateException;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcIncidentRepository implements IncidentRepository {

	private static final String NEWEST_FIRST = " ORDER BY created_at DESC, id";

	private static final RowMapper<Incident> INCIDENT = (row, number) -> new Incident(
		uuid(row, "id"),
		uuid(row, "service_id"),
		row.getString("title"),
		row.getString("description"),
		enumValue(row, "severity", IncidentSeverity.class),
		enumValue(row, "status", IncidentStatus.class),
		row.getString("resolution_summary"),
		instant(row, "created_at"),
		instant(row, "updated_at"),
		instant(row, "resolved_at"),
		row.getLong("version"));

	private final JdbcTemplate jdbc;

	public JdbcIncidentRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public Incident save(Incident incident) {
		Incident stored = incident.withVersion(incident.version() + 1);
		if (incident.version() == Incident.NOT_STORED) {
			insert(stored);
		}
		else {
			update(stored, incident.version());
		}
		return stored;
	}

	private void insert(Incident incident) {
		// CLOB columns come last: Oracle rejects long VARCHAR2 binds that follow a LOB bind (ORA-24816).
		jdbc.update("""
			INSERT INTO incidents (id, service_id, title, description, severity, status,
				created_at, updated_at, resolved_at, version, resolution_summary)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
			""",
			text(incident.id()), text(incident.serviceId()), incident.title(), incident.description(),
			text(incident.severity()), text(incident.status()), timestamp(incident.createdAt()),
			timestamp(incident.updatedAt()), timestamp(incident.resolvedAt()), incident.version(),
			incident.resolutionSummary());
	}

	/**
	 * Compare-and-set on the version. A concurrent writer blocks on the row lock until the first
	 * transaction ends and then matches no row, so exactly one of two competing updates succeeds.
	 */
	private void update(Incident incident, long expectedVersion) {
		int updated = jdbc.update("""
			UPDATE incidents
			SET title = ?, description = ?, severity = ?, status = ?, updated_at = ?, resolved_at = ?,
				version = ?, resolution_summary = ?
			WHERE id = ? AND version = ?
			""",
			incident.title(), incident.description(), text(incident.severity()), text(incident.status()),
			timestamp(incident.updatedAt()), timestamp(incident.resolvedAt()), incident.version(),
			incident.resolutionSummary(), text(incident.id()), expectedVersion);
		if (updated == 0) {
			throw new ConcurrentUpdateException("incident", incident.id());
		}
	}

	@Override
	public Optional<Incident> findById(UUID id) {
		return jdbc.query("SELECT * FROM incidents WHERE id = ?", INCIDENT, text(id)).stream().findFirst();
	}

	@Override
	public IncidentPage findPage(IncidentFilter filter, long offset, int limit) {
		List<String> conditions = new ArrayList<>();
		List<Object> values = new ArrayList<>();
		addCondition(conditions, values, "service_id", text(filter.serviceId()));
		addCondition(conditions, values, "status", text(filter.status()));
		addCondition(conditions, values, "severity", text(filter.severity()));
		// Only fixed column names are concatenated; every value is bound.
		String where = conditions.isEmpty() ? "" : " WHERE " + String.join(" AND ", conditions);

		Long total = jdbc.queryForObject("SELECT COUNT(*) FROM incidents" + where, Long.class, values.toArray());
		values.add(offset);
		values.add(limit);
		List<Incident> content = jdbc.query("SELECT * FROM incidents" + where + NEWEST_FIRST
			+ " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY", INCIDENT, values.toArray());
		return new IncidentPage(content, total == null ? 0 : total);
	}

	@Override
	public List<Incident> findByStatus(IncidentStatus status) {
		return jdbc.query("SELECT * FROM incidents WHERE status = ?" + NEWEST_FIRST, INCIDENT, text(status));
	}

	private static void addCondition(List<String> conditions, List<Object> values, String column, String value) {
		if (value != null) {
			conditions.add(column + " = ?");
			values.add(value);
		}
	}

}
