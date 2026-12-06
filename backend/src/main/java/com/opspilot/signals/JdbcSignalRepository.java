package com.opspilot.signals;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

@Repository
public class JdbcSignalRepository {
    private static final TypeReference<Map<String, Object>> EVIDENCE_TYPE = new TypeReference<>() {};
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public JdbcSignalRepository(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    public void lockIngestion() {
        // Must be called inside the ingestion transaction, before reading receipts.
        jdbc.queryForObject("SELECT id FROM signal_ingestion_lock WHERE id = 1 FOR UPDATE", Integer.class);
    }

    public Optional<Receipt> receipt(String key) {
        return jdbc.query("SELECT request_json, incident_id, action FROM signal_receipts WHERE idempotency_key = ?",
            (rs, row) -> new Receipt(mapper.readTree(rs.getString("request_json")),
                new SignalResponse(uuidOrNull(rs.getString("incident_id")), rs.getString("action"))),
            key).stream().findFirst();
    }

    public boolean matches(Receipt receipt, SignalRequest request) {
        // JSON object equality ignores property order and handles nested evidence.
        return receipt.request().equals(mapper.valueToTree(request));
    }

    public void saveReceipt(String key, SignalRequest request, SignalResponse response) {
        jdbc.update("""
            INSERT INTO signal_receipts(idempotency_key, request_json, incident_id, action, created_at)
            VALUES (?, ?, ?, ?, ?)
            """, key, mapper.writeValueAsString(request),
            response.incidentId() == null ? null : response.incidentId().toString(),
            response.action(), Instant.now().atOffset(ZoneOffset.UTC));
    }

    public Optional<UUID> activeIncident(UUID serviceId, String dedupeKey) {
        return jdbc.query("SELECT incident_id FROM active_signals WHERE service_id = ? AND dedupe_key = ?",
            (rs, row) -> UUID.fromString(rs.getString("incident_id")),
            serviceId.toString(), dedupeKey).stream().findFirst();
    }

    public void removeActive(UUID serviceId, String dedupeKey) {
        jdbc.update("DELETE FROM active_signals WHERE service_id = ? AND dedupe_key = ?", serviceId.toString(), dedupeKey);
    }

    public void addActive(UUID serviceId, String dedupeKey, UUID incidentId) {
        jdbc.update("INSERT INTO active_signals(service_id, dedupe_key, incident_id) VALUES (?, ?, ?)",
            serviceId.toString(), dedupeKey, incidentId.toString());
    }

    public void append(UUID incidentId, SignalRequest request) {
        jdbc.update("""
            INSERT INTO signal_events(incident_id, kind, observed_at, summary, evidence_json)
            VALUES (?, ?, ?, ?, ?)
            """, incidentId.toString(), request.kind().name(), request.observedAt().atOffset(ZoneOffset.UTC),
            request.summary(), request.evidence() == null ? null : mapper.writeValueAsString(request.evidence()));
    }

    public List<SignalEvent> events(UUID incidentId) {
        return jdbc.query("SELECT * FROM signal_events WHERE incident_id = ? ORDER BY event_id",
            (rs, row) -> new SignalEvent(incidentId, SignalKind.valueOf(rs.getString("kind")),
                rs.getObject("observed_at", OffsetDateTime.class).toInstant(), rs.getString("summary"),
                rs.getString("evidence_json") == null ? null : mapper.readValue(rs.getString("evidence_json"), EVIDENCE_TYPE)),
            incidentId.toString());
    }

    private static UUID uuidOrNull(String value) {
        return value == null ? null : UUID.fromString(value);
    }

    public record Receipt(tools.jackson.databind.JsonNode request, SignalResponse response) {}
}
