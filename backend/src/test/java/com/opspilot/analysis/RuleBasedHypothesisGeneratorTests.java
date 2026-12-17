package com.opspilot.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.incident.IncidentStatus;
import org.junit.jupiter.api.Test;

class RuleBasedHypothesisGeneratorTests {

	private static final Instant DETECTED = Instant.parse("2026-12-01T10:00:00Z");

	private final RuleBasedHypothesisGenerator generator = new RuleBasedHypothesisGenerator();

	@Test
	void flagsRecentDeploymentAsLikelyCause() {
		AnalysisContext context = context("Checkout errors", "500s rising",
			source("E1", SourceKind.EVIDENCE, "DEPLOYMENT from ci", "checkout v2.4 deployed", DETECTED.minusSeconds(900), null));

		AnalysisDraft draft = generator.generate(context).draft();

		assertThat(draft.hypotheses().get(0).statement()).contains("recent deployment");
		assertThat(draft.hypotheses().get(0).citations()).containsExactly("E1");
		assertThat(draft.nextSteps()).anySatisfy(step -> assertThat(step.citations()).contains("E1"));
	}

	@Test
	void ignoresChangesOutsideTheRecentWindow() {
		AnalysisContext context = context("Checkout errors", "500s rising",
			source("E1", SourceKind.EVIDENCE, "DEPLOYMENT from ci", "v2.3 deployed",
				DETECTED.minusSeconds(3 * 3600), null));

		assertThat(generator.generate(context).draft().hypotheses())
			.noneMatch(h -> h.statement().contains("recent deployment"));
	}

	@Test
	void recognisesFailureSignatureInEvidenceAndCitesIt() {
		AnalysisContext context = context("Checkout slow", null,
			source("E1", SourceKind.EVIDENCE, "LOG from loki", "HikariPool-1 - Connection is not available", DETECTED, null),
			source("E2", SourceKind.EVIDENCE, "METRIC", "connection pool exhausted: 50/50 active", DETECTED, null));

		Hypothesis top = generator.generate(context).draft().hypotheses().get(0);

		assertThat(top.statement()).contains("connection pool");
		assertThat(top.citations()).containsExactly("E1", "E2");
		assertThat(top.confidence()).isEqualTo(0.45, org.assertj.core.data.Offset.offset(1e-9));
	}

	@Test
	void recognisesGcPausesAndPodRestartsInMetricNames() {
		AnalysisContext context = context("Search latency spike", null,
			source("E1", SourceKind.EVIDENCE, "METRIC from prometheus",
				"jvm_gc_pause_seconds p99 = 2.4s; container restarts = 7 in 15m", DETECTED, null));

		List<Hypothesis> hypotheses = generator.generate(context).draft().hypotheses();

		assertThat(hypotheses).extracting(Hypothesis::statement)
			.contains("Memory exhaustion in the affected service", "Crash-looping or repeatedly restarting workload");
		assertThat(hypotheses).allSatisfy(h -> assertThat(h.citations()).containsExactly("E1"));
	}

	@Test
	void aRoutineRestartNoteIsNotMistakenForCrashLooping() {
		AnalysisContext context = context("Checkout slow", null,
			source("N1", SourceKind.NOTE, "Note", "We restarted the service once to pick up the new config", DETECTED, null));

		assertThat(generator.generate(context).draft().hypotheses())
			.noneMatch(h -> h.statement().contains("Crash-looping"));
	}

	@Test
	void signatureOnlyInDescriptionHasLowConfidenceAndNoCitations() {
		AnalysisContext context = context("Public API down", "Clients report TLS handshake failures");

		Hypothesis hypothesis = generator.generate(context).draft().hypotheses().get(0);

		assertThat(hypothesis.statement()).contains("TLS certificate");
		assertThat(hypothesis.confidence()).isEqualTo(0.25);
		assertThat(hypothesis.citations()).isEmpty();
	}

	@Test
	void suggestsRecurrenceOfCloselySimilarIncidentAndItsRunbook() {
		AnalysisContext context = context("Ledger replication stalled", null,
			source("I1", SourceKind.SIMILAR_INCIDENT, "Ledger replication lag", "Resolution: restart slot", DETECTED, 0.8),
			source("R1", SourceKind.RUNBOOK, "Replication slot recovery", "Steps: ...", DETECTED, 0.4));

		AnalysisDraft draft = generator.generate(context).draft();

		assertThat(draft.hypotheses()).anySatisfy(h -> {
			assertThat(h.statement()).startsWith("Recurrence of a previously resolved failure");
			assertThat(h.citations()).containsExactly("I1");
			assertThat(h.confidence()).isLessThanOrEqualTo(RuleBasedHypothesisGenerator.MAX_CONFIDENCE);
		});
		assertThat(draft.nextSteps()).anySatisfy(step -> assertThat(step.action()).startsWith("Follow runbook R1"));
	}

	@Test
	void admitsInsufficientEvidenceAndAsksForIt() {
		AnalysisDraft draft = generator.generate(context("Something is wrong", "Users unhappy")).draft();

		assertThat(draft.hypotheses()).singleElement().satisfies(h -> {
			assertThat(h.statement()).startsWith("Insufficient evidence");
			assertThat(h.confidence()).isEqualTo(0.10);
		});
		assertThat(draft.nextSteps()).anySatisfy(step -> assertThat(step.action()).startsWith("Attach evidence"));
	}

	@Test
	void neverExceedsConfidenceCapAndOrdersByConfidence() {
		List<ContextSource> sources = new ArrayList<>();
		for (int i = 1; i <= 10; i++) {
			sources.add(source("E" + i, SourceKind.EVIDENCE, "LOG", "request timed out after 30s", DETECTED, null));
		}
		AnalysisDraft draft = generator.generate(context("Timeouts", "disk full on node", sources.toArray(ContextSource[]::new))).draft();

		assertThat(draft.hypotheses()).allSatisfy(h ->
			assertThat(h.confidence()).isLessThanOrEqualTo(RuleBasedHypothesisGenerator.MAX_CONFIDENCE));
		assertThat(draft.hypotheses()).isSortedAccordingTo((a, b) -> Double.compare(b.confidence(), a.confidence()));
	}

	private static AnalysisContext context(String title, String description, ContextSource... sources) {
		Incident incident = new Incident(UUID.randomUUID(), UUID.randomUUID(), title, description,
			IncidentSeverity.HIGH, IncidentStatus.OPEN, null, DETECTED, DETECTED, null);
		return new AnalysisContext(incident, "Checkout", List.of(sources), DETECTED);
	}

	private static ContextSource source(
			String label, SourceKind kind, String title, String content, Instant timestamp, Double score) {
		return new ContextSource(label, kind, UUID.randomUUID(), title, content, timestamp, score);
	}

}
