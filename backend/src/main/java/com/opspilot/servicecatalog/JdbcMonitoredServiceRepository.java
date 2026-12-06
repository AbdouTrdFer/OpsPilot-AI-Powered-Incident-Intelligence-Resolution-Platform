package com.opspilot.servicecatalog;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcMonitoredServiceRepository implements MonitoredServiceRepository {
    private final JdbcTemplate jdbc;

    public JdbcMonitoredServiceRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public MonitoredService save(MonitoredService service) {
        jdbc.update("""
            INSERT INTO monitored_services(id, name, description, created_at) VALUES (?, ?, ?, ?)
            """, service.id().toString(), service.name(), service.description(),
            service.createdAt().atOffset(ZoneOffset.UTC));
        return service;
    }

    @Override
    public Optional<MonitoredService> findById(UUID id) {
        return jdbc.query("SELECT * FROM monitored_services WHERE id = ?", (rs, row) ->
            new MonitoredService(UUID.fromString(rs.getString("id")), rs.getString("name"),
                rs.getString("description"), rs.getObject("created_at", OffsetDateTime.class).toInstant()),
            id.toString()).stream().findFirst();
    }
}
