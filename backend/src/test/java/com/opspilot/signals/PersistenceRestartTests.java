package com.opspilot.signals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.opspilot.OpspilotBackendApplication;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.servicecatalog.MonitoredServiceApplicationService;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

class PersistenceRestartTests {
    @Test
    void newApplicationContextRecoversServicesIncidentsEvidenceDedupeAndReceipts() {
        SignalRequest failure;
        SignalRequest recovery;
        SignalResponse first;
        SignalResponse ignored;
        String key = UUID.randomUUID().toString();
        String ignoredKey = UUID.randomUUID().toString();
        try (var app = start()) {
            var services = app.getBean(MonitoredServiceApplicationService.class);
            var signals = app.getBean(SignalApplicationService.class);
            var service = services.register("restart-" + UUID.randomUUID(), "Stored in the database");
            failure = new SignalRequest(service.id(), "test", SignalKind.PROBE_FAILURE, "http:api",
                Instant.parse("2026-12-05T10:00:00.123456789Z"), "API down", Map.of("status", 503));
            recovery = new SignalRequest(service.id(), "test", SignalKind.RECOVERY, "http:other",
                Instant.now(), "Other target recovered", null);
            first = signals.accept(key, failure);
            ignored = signals.accept(ignoredKey, recovery);
            assertThat(ignored.action()).isEqualTo("IGNORED");
        }
        // The first datasource and every application bean are closed, then recreated.
        try (var app = start()) {
            var signals = app.getBean(SignalApplicationService.class);
            assertThat(app.getBean(MonitoredServiceApplicationService.class).get(failure.serviceId()).description())
                .isEqualTo("Stored in the database");
            assertThat(app.getBean(IncidentApplicationService.class).get(first.incidentId()).serviceId())
                .isEqualTo(failure.serviceId());
            assertThat(signals.accept(key, failure)).isEqualTo(first);
            assertThat(signals.accept(ignoredKey, recovery)).isEqualTo(ignored);
            assertThat(signals.events(first.incidentId())).hasSize(1);
            var next = signals.accept(UUID.randomUUID().toString(), failure);
            assertThat(next.incidentId()).isEqualTo(first.incidentId());
            assertThat(next.action()).isEqualTo("EVIDENCE_ADDED");
            var changed = new SignalRequest(failure.serviceId(), failure.source(), failure.kind(),
                failure.dedupeKey(), failure.observedAt(), "different payload", failure.evidence());
            assertThatThrownBy(() -> signals.accept(key, changed)).isInstanceOf(IllegalArgumentException.class);
            assertThat(signals.events(first.incidentId())).hasSize(2);
            var flyway = app.getBean(Flyway.class);
            flyway.validate();
            assertThat(flyway.info().applied()).hasSize(2);
            assertThat(flyway.migrate().migrationsExecuted).isZero();
        }
    }

    private ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(OpspilotBackendApplication.class)
            .web(WebApplicationType.NONE).profiles("test").run();
    }
}
