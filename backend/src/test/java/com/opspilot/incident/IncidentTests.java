package com.opspilot.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class IncidentTests {

	private static final UUID INCIDENT_ID = UUID.fromString("00000000-0000-0000-0000-000000000101");
	private static final UUID SERVICE_ID = UUID.fromString("00000000-0000-0000-0000-000000000201");
	private static final Instant CREATED_AT = Instant.parse("2026-11-18T12:00:00Z");

	@Test
	void startsInvestigationWithoutResolutionMetadata() {
		Instant transitionTime = CREATED_AT.plusSeconds(60);

		Incident investigating = openIncident().transitionTo(
			IncidentStatus.INVESTIGATING,
			null,
			transitionTime);

		assertThat(investigating.status()).isEqualTo(IncidentStatus.INVESTIGATING);
		assertThat(investigating.updatedAt()).isEqualTo(transitionTime);
		assertThat(investigating.resolutionSummary()).isNull();
		assertThat(investigating.resolvedAt()).isNull();
	}

	@Test
	void trimsResolutionSummaryAndRecordsResolutionTime() {
		Instant transitionTime = CREATED_AT.plusSeconds(120);
		Incident investigating = openIncident().transitionTo(
			IncidentStatus.INVESTIGATING,
			null,
			CREATED_AT.plusSeconds(60));

		Incident resolved = investigating.transitionTo(
			IncidentStatus.RESOLVED,
			"  Rolled back the faulty deployment  ",
			transitionTime);

		assertThat(resolved.resolutionSummary()).isEqualTo("Rolled back the faulty deployment");
		assertThat(resolved.resolvedAt()).isEqualTo(transitionTime);
	}

	@Test
	void preventsSkippingInvestigation() {
		assertThatThrownBy(() -> openIncident().transitionTo(
			IncidentStatus.RESOLVED,
			"Restarted service",
			CREATED_AT.plusSeconds(60)))
			.isInstanceOf(InvalidIncidentStatusTransitionException.class)
			.hasMessageContaining("OPEN")
			.hasMessageContaining("RESOLVED");
	}

	@Test
	void requiresResolutionSummary() {
		Incident investigating = openIncident().transitionTo(
			IncidentStatus.INVESTIGATING,
			null,
			CREATED_AT.plusSeconds(60));

		assertThatThrownBy(() -> investigating.transitionTo(
			IncidentStatus.RESOLVED,
			"   ",
			CREATED_AT.plusSeconds(120)))
			.isInstanceOf(MissingResolutionSummaryException.class);
	}

	private Incident openIncident() {
		return new Incident(
			INCIDENT_ID,
			SERVICE_ID,
			"Payment failure",
			"Payment API returns 500",
			IncidentSeverity.HIGH,
			IncidentStatus.OPEN,
			null,
			CREATED_AT,
			CREATED_AT,
			null);
	}
}
