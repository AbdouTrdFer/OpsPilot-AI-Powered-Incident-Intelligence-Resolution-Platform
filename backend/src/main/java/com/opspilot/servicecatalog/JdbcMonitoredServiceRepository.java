package com.opspilot.servicecatalog;

import static com.opspilot.persistence.JdbcValues.instant;
import static com.opspilot.persistence.JdbcValues.text;
import static com.opspilot.persistence.JdbcValues.timestamp;
import static com.opspilot.persistence.JdbcValues.uuid;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcMonitoredServiceRepository implements MonitoredServiceRepository {

	private static final RowMapper<MonitoredService> SERVICE = (row, number) -> new MonitoredService(
		uuid(row, "id"),
		row.getString("name"),
		row.getString("description"),
		instant(row, "created_at"));

	private final JdbcTemplate jdbc;

	public JdbcMonitoredServiceRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Override
	public MonitoredService save(MonitoredService service) {
		jdbc.update("INSERT INTO monitored_services (id, name, description, created_at) VALUES (?, ?, ?, ?)",
			text(service.id()), service.name(), service.description(), timestamp(service.createdAt()));
		return service;
	}

	@Override
	public Optional<MonitoredService> findById(UUID id) {
		return jdbc.query("SELECT * FROM monitored_services WHERE id = ?", SERVICE, text(id)).stream().findFirst();
	}

	@Override
	public Optional<MonitoredService> findByName(String name) {
		return jdbc.query("SELECT * FROM monitored_services WHERE LOWER(name) = LOWER(?) ORDER BY created_at, id",
			SERVICE, name).stream().findFirst();
	}

	@Override
	public List<MonitoredService> findAll() {
		return jdbc.query("SELECT * FROM monitored_services ORDER BY LOWER(name), created_at, id", SERVICE);
	}

}
