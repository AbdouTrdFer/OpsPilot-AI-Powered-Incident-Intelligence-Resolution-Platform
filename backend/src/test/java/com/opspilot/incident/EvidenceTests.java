package com.opspilot.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class EvidenceTests {

	private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

	@Test
	void rejectsBlankContent() {
		assertThatIllegalArgumentException()
			.isThrownBy(() -> evidence(UUID.randomUUID(), "   ", T0))
			.withMessageContaining("blank");
	}

	@Test
	void rejectsOversizedContent() {
		String oversized = "x".repeat(Evidence.MAX_CONTENT_LENGTH + 1);

		assertThatIllegalArgumentException()
			.isThrownBy(() -> evidence(UUID.randomUUID(), oversized, T0))
			.withMessageContaining("at most");
	}

	@Test
	void repositoryReturnsIncidentEvidenceOldestObservationFirst() {
		InMemoryEvidenceRepository repository = new InMemoryEvidenceRepository();
		UUID incidentId = UUID.randomUUID();
		Evidence later = repository.save(evidence(incidentId, "p99 latency 4s", T0.plusSeconds(60)));
		Evidence earlier = repository.save(evidence(incidentId, "deploy v42", T0));
		repository.save(evidence(UUID.randomUUID(), "other incident", T0));

		assertThat(repository.findByIncidentId(incidentId)).containsExactly(earlier, later);
	}

	private static Evidence evidence(UUID incidentId, String content, Instant observedAt) {
		return new Evidence(UUID.randomUUID(), incidentId, EvidenceType.METRIC, "grafana", content, observedAt, T0);
	}

}
