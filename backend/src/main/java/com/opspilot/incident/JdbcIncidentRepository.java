package com.opspilot.incident;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class JdbcIncidentRepository implements IncidentRepository {
    private final JdbcTemplate jdbc;

    public JdbcIncidentRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Incident save(Incident incident) {
        jdbc.update("""
            INSERT INTO incidents(id, service_id, title, description, severity, status, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """, incident.id().toString(), incident.serviceId().toString(), incident.title(),
            incident.description(), incident.severity().name(), incident.status().name(),
            incident.createdAt().atOffset(ZoneOffset.UTC));
        return incident;
    }

    @Override
    public Optional<Incident> findById(UUID id) {
        return jdbc.query("SELECT * FROM incidents WHERE id = ?", (rs, row) ->
            new Incident(UUID.fromString(rs.getString("id")), UUID.fromString(rs.getString("service_id")),
                rs.getString("title"), rs.getString("description"),
                IncidentSeverity.valueOf(rs.getString("severity")), IncidentStatus.valueOf(rs.getString("status")),
                rs.getObject("created_at", OffsetDateTime.class).toInstant()),
            id.toString()).stream().findFirst();
    }
}
