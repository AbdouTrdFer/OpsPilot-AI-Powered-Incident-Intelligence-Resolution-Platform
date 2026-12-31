package com.opspilot.alerting;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.opspilot.alerting.AlertNotification.Alert;
import com.opspilot.incident.Evidence;
import com.opspilot.incident.IncidentSeverity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AlertTextTests {

	private static final Instant START = Instant.parse("2026-12-31T10:00:00Z");

	@ParameterizedTest
	@CsvSource({"critical,CRITICAL", "Page,CRITICAL", "error,HIGH", "warning,MEDIUM", "info,LOW", "banana,MEDIUM", ",MEDIUM"})
	void mapsSeverityLabels(String label, IncidentSeverity expected) {
		assertThat(AlertText.severity(alert(label == null ? Map.of() : Map.of("severity", label), Map.of())))
			.isEqualTo(expected);
	}

	@Test
	void copesWithMissingLabelsAndAnnotations() {
		Alert bare = new Alert("firing", null, null, START, null, null, "f");

		assertThat(AlertText.title(List.of(bare), bare)).isEqualTo("Unnamed alert");
		assertThat(AlertText.description(bare)).isEmpty();
		assertThat(AlertText.evidence(bare)).isEqualTo("FIRING Unnamed alert since 2026-12-31T10:00:00Z");
	}

	@Test
	void staysWithinTheLimitsOfAnIncident() {
		Alert huge = alert(Map.of("alertname", "A".repeat(500)), Map.of("description", "😀".repeat(5000)));

		assertThat(AlertText.title(List.of(huge, huge, huge), huge)).hasSize(150).endsWith("… (+2 more alerts)");
		assertThat(AlertText.description(huge).length()).isBetween(999, 1000);
		assertThat(AlertText.evidence(huge).length()).isLessThanOrEqualTo(Evidence.MAX_CONTENT_LENGTH);
	}

	@Test
	void doesNotSplitSurrogatePairs() {
		assertThat(AlertText.truncate("a😀😀", 4)).isEqualTo("a😀…");
		assertThat(AlertText.truncate("a😀😀", 3)).isEqualTo("a…");
	}

	@Test
	void neverObservesAnAlertInTheFuture() {
		Alert ahead = new Alert("firing", Map.of(), Map.of(), Instant.now().plusSeconds(3600), null, null, "f");

		assertThat(AlertText.observedAt(ahead)).isBeforeOrEqualTo(Instant.now());
	}

	private static Alert alert(Map<String, String> labels, Map<String, String> annotations) {
		return new Alert("firing", labels, annotations, START, null, null, "f");
	}

}
