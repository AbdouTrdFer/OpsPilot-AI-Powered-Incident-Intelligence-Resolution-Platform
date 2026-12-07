package com.opspilot.signals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import com.opspilot.servicecatalog.MonitoredServiceApplicationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@ActiveProfiles("test")
class SignalPersistenceIntegrationTests {
    @Autowired private SignalApplicationService signals;
    @Autowired private MonitoredServiceApplicationService services;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    void concurrentReplaysCommitExactlyOneIncidentAndEvent() throws Exception {
        SignalRequest request = request();
        String key = UUID.randomUUID().toString();
        var executor = Executors.newFixedThreadPool(6);
        try {
            List<Callable<SignalResponse>> calls = new ArrayList<>();
            for (int i = 0; i < 12; i++) calls.add(() -> signals.accept(key, request));
            var futures = executor.invokeAll(calls, 30, TimeUnit.SECONDS);
            SignalResponse first = futures.get(0).get();
            for (var future : futures) assertThat(future.get()).isEqualTo(first);
            assertThat(signals.events(first.incidentId())).hasSize(1);
            assertThat(count("incidents", "service_id", request.serviceId().toString())).isEqualTo(1);
            assertThat(count("signal_receipts", "idempotency_key", key)).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void concurrentDifferentKeysForSameTargetShareOneIncident() throws Exception {
        SignalRequest request = request();
        var executor = Executors.newFixedThreadPool(4);
        try {
            List<Callable<SignalResponse>> calls = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                String key = UUID.randomUUID().toString();
                calls.add(() -> signals.accept(key, request));
            }
            var futures = executor.invokeAll(calls, 30, TimeUnit.SECONDS);
            var incidentId = futures.get(0).get().incidentId();
            for (var future : futures) assertThat(future.get().incidentId()).isEqualTo(incidentId);
            assertThat(signals.events(incidentId)).hasSize(8);
            assertThat(count("incidents", "service_id", request.serviceId().toString())).isEqualTo(1);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void failedReceiptInsertRollsBackIncidentActiveMappingAndEvidence() {
        SignalRequest request = request();
        // Force a failure at the final insert, after the other writes have happened.
        String oversizedKey = "k".repeat(151);
        // Oracle and H2 translate length violations differently. Assert the JDBC
        // failure and affected column; the checks below prove transaction rollback.
        assertThatThrownBy(() -> signals.accept(oversizedKey, request))
            .isInstanceOf(DataAccessException.class)
            .hasRootCauseInstanceOf(SQLException.class)
            .hasMessageContaining("IDEMPOTENCY_KEY");
        assertThat(count("incidents", "service_id", request.serviceId().toString())).isZero();
        assertThat(count("active_signals", "service_id", request.serviceId().toString())).isZero();
        assertThat(count("signal_receipts", "idempotency_key", oversizedKey)).isZero();

        SignalResponse retry = signals.accept(UUID.randomUUID().toString(), request);
        assertThat(retry.action()).isEqualTo("CREATED");
        assertThat(signals.events(retry.incidentId())).hasSize(1);
    }

    @Test
    void preservesLargeUnicodeEvidenceAndNanosecondTimestamps() {
        SignalRequest base = request();
        Map<String, Object> evidence = Map.of("message", "é".repeat(5000),
            "nested", Map.of("status", 503, "labels", List.of("api", "worker")));
        SignalRequest request = new SignalRequest(base.serviceId(), base.source(), base.kind(), base.dedupeKey(),
            Instant.parse("2026-12-05T10:15:30.123456789Z"), "Échec du service", evidence);
        String key = UUID.randomUUID().toString();
        SignalResponse first = signals.accept(key, request);
        assertThat(signals.accept(key, request)).isEqualTo(first);
        SignalEvent event = signals.events(first.incidentId()).get(0);
        assertThat(event.evidence()).isEqualTo(evidence);
        assertThat(event.observedAt()).isEqualTo(request.observedAt());
        assertThat(event.summary()).isEqualTo(request.summary());
    }

    @Test
    void foreignKeysPreventOrphanedIncidents() {
        assertThatThrownBy(() -> jdbc.update("""
            INSERT INTO incidents(id, service_id, title, severity, status, created_at)
            VALUES (?, ?, 'orphan', 'HIGH', 'OPEN', CURRENT_TIMESTAMP)
            """, UUID.randomUUID().toString(), UUID.randomUUID().toString()))
            .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void resolvedIncidentAllowsNewIncidentWithoutChangingOldReceipt() {
        SignalRequest request = request();
        String key = UUID.randomUUID().toString();
        SignalResponse first = signals.accept(key, request);
        // There is no public lifecycle endpoint yet; model an existing resolved row.
        new TransactionTemplate(transactions).executeWithoutResult(status ->
            jdbc.update("UPDATE incidents SET status = 'RESOLVED' WHERE id = ?", first.incidentId().toString()));
        SignalResponse next = signals.accept(UUID.randomUUID().toString(), request);
        assertThat(next.action()).isEqualTo("CREATED");
        assertThat(next.incidentId()).isNotEqualTo(first.incidentId());
        assertThat(signals.accept(key, request)).isEqualTo(first);
    }

    private SignalRequest request() {
        UUID serviceId = services.register("persistence-" + UUID.randomUUID(), null).id();
        return new SignalRequest(serviceId, "test", SignalKind.PROBE_FAILURE, "http:api",
            Instant.now(), "API unavailable", Map.of("statusCode", 503));
    }

    private int count(String table, String column, String value) {
        // Table/column are fixed test literals; only the value is external data.
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + column + " = ?", Integer.class, value);
    }
}
