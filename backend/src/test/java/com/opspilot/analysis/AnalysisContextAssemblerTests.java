package com.opspilot.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.opspilot.incident.EvidenceType;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.incident.IncidentStatus;
import com.opspilot.runbook.RunbookRequest;
import org.junit.jupiter.api.Test;

class AnalysisContextAssemblerTests {

	private final AnalysisFixtures fixtures = new AnalysisFixtures();

	@Test
	void labelsEvidenceNotesSimilarIncidentsAndRunbooks() {
		UUID serviceId = fixtures.service("Checkout");
		Incident past = fixtures.incidents.create(serviceId, "Checkout database pool exhausted",
			"Requests timing out", IncidentSeverity.HIGH);
		fixtures.incidents.transitionStatus(past.id(), IncidentStatus.INVESTIGATING, null);
		fixtures.incidents.transitionStatus(past.id(), IncidentStatus.RESOLVED, "Fixed connection leak in v2.3");
		fixtures.runbooks.create(new RunbookRequest(null, "Database pool exhausted",
			"Requests timing out waiting for a connection", "1. Check pool metrics", List.of("database")));
		Incident current = fixtures.incidents.create(serviceId, "Checkout requests timing out",
			"Database pool exhausted", IncidentSeverity.CRITICAL);
		fixtures.incidents.addEvidence(current.id(), EvidenceType.DEPLOYMENT, "ci", "checkout v2.4 deployed",
			Instant.now().minusSeconds(600));
		fixtures.incidents.addEvidence(current.id(), EvidenceType.LOG, "loki", "HikariPool timeout after 30000ms",
			Instant.now().minusSeconds(60));
		fixtures.incidents.addNote(current.id(), "Errors began right after the deploy");

		AnalysisContext context = fixtures.assembler.assemble(current.id());

		assertThat(context.serviceName()).isEqualTo("Checkout");
		assertThat(context.labels()).containsExactly("E1", "E2", "N1", "I1", "R1");
		assertThat(context.source("E1")).hasValueSatisfying(source -> {
			assertThat(source.title()).isEqualTo("DEPLOYMENT from ci");
			assertThat(source.content()).isEqualTo("checkout v2.4 deployed");
		});
		assertThat(context.source("I1")).hasValueSatisfying(source -> {
			assertThat(source.referenceId()).isEqualTo(past.id());
			assertThat(source.content()).contains("Fixed connection leak");
			assertThat(source.score()).isPositive();
		});
		assertThat(context.source("X9")).isEmpty();
	}

	@Test
	void keepsOnlyTheMostRecentEvidenceAndTruncatesLongText() {
		UUID serviceId = fixtures.service("Search");
		Incident incident = fixtures.incidents.create(serviceId, "Search errors", null, IncidentSeverity.LOW);
		Instant start = Instant.now().minusSeconds(3600);
		for (int i = 0; i < AnalysisContextAssembler.MAX_EVIDENCE + 5; i++) {
			fixtures.incidents.addEvidence(incident.id(), EvidenceType.LOG, null, "line " + i, start.plusSeconds(i));
		}
		fixtures.incidents.addNote(incident.id(), "x".repeat(1_500));

		AnalysisContext context = fixtures.assembler.assemble(incident.id());

		List<ContextSource> evidence = context.sourcesOf(SourceKind.EVIDENCE);
		assertThat(evidence).hasSize(AnalysisContextAssembler.MAX_EVIDENCE);
		assertThat(evidence.get(0).content()).isEqualTo("line 5");
		assertThat(context.sourcesOf(SourceKind.NOTE).get(0).content())
			.hasSize(AnalysisContextAssembler.MAX_ITEM_LENGTH)
			.endsWith("…");
	}

}
