package com.opspilot.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.incident.IncidentStatus;
import org.junit.jupiter.api.Test;

class AnalysisGuardrailsTests {

	private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

	private final AnalysisGuardrails guardrails = new AnalysisGuardrails();
	private final AnalysisContext context = context("E1", "E2", "I1");

	@Test
	void removesUnknownAndMalformedCitationsAndNormalizesValidOnes() {
		AnalysisDraft draft = draft(new Hypothesis("Pool leak", 0.6, "why", List.of("[e1]", "E7", "E1", "evidence 2", "I1")));

		GuardedDraft guarded = guardrails.apply(draft, context);

		assertThat(guarded.draft().hypotheses().get(0).citations()).containsExactly("E1", "I1");
		assertThat(guarded.adjustments()).anyMatch(a -> a.contains("'E7'"));
		assertThat(guarded.adjustments()).anyMatch(a -> a.contains("'evidence 2'"));
	}

	@Test
	void clampsConfidenceAndCapsUncitedHypotheses() {
		AnalysisDraft draft = draft(
			new Hypothesis("Overconfident", 1.7, "", List.of("E1")),
			new Hypothesis("Negative", -0.2, "", List.of("E2")),
			new Hypothesis("Unsupported guess", 0.9, "", List.of()),
			new Hypothesis("Not a number", Double.NaN, "", List.of("E1")));

		List<Hypothesis> hypotheses = guardrails.apply(draft, context).draft().hypotheses();

		assertThat(hypotheses).extracting(Hypothesis::confidence)
			.allSatisfy(c -> assertThat(c).isBetween(0.0, 1.0));
		assertThat(hypotheses).filteredOn(h -> h.statement().equals("Unsupported guess"))
			.singleElement().extracting(Hypothesis::confidence).isEqualTo(AnalysisGuardrails.UNCITED_CONFIDENCE_CAP);
		assertThat(hypotheses.get(0).statement()).isEqualTo("Overconfident");
	}

	@Test
	void boundsHypothesisAndStepCounts() {
		List<Hypothesis> many = new ArrayList<>();
		List<RecommendedStep> steps = new ArrayList<>();
		for (int i = 0; i < 9; i++) {
			many.add(new Hypothesis("H" + i, i / 10.0, "", List.of("E1")));
			steps.add(new RecommendedStep("Check " + i, "", List.of()));
		}

		AnalysisDraft guarded = guardrails.apply(new AnalysisDraft("s", many, steps), context).draft();

		assertThat(guarded.hypotheses()).hasSize(AnalysisGuardrails.MAX_HYPOTHESES);
		assertThat(guarded.hypotheses().get(0).statement()).isEqualTo("H8");
		assertThat(guarded.nextSteps()).hasSize(AnalysisGuardrails.MAX_STEPS);
	}

	@Test
	void marksDestructiveStepsAsRequiringHumanApproval() {
		AnalysisDraft draft = new AnalysisDraft("s",
			List.of(new Hypothesis("Bad deploy", 0.5, "", List.of("E1"))),
			List.of(
				new RecommendedStep("Roll back checkout to v2.3", "Deploy preceded errors", List.of("E1")),
				new RecommendedStep("kubectl delete pod checkout-7f9", "", List.of()),
				new RecommendedStep("Inspect pool metrics", "Read-only", List.of())));

		List<RecommendedStep> steps = guardrails.apply(draft, context).draft().nextSteps();

		assertThat(steps.get(0).reason()).startsWith(AnalysisGuardrails.APPROVAL_PREFIX);
		assertThat(steps.get(1).reason()).startsWith(AnalysisGuardrails.APPROVAL_PREFIX);
		assertThat(steps.get(2).reason()).isEqualTo("Read-only");
	}

	@Test
	void truncatesOversizedText() {
		AnalysisDraft draft = draft(new Hypothesis("x".repeat(1_000), 0.5, "y".repeat(5_000), List.of("E1")));

		Hypothesis hypothesis = guardrails.apply(draft, context).draft().hypotheses().get(0);

		assertThat(hypothesis.statement()).hasSize(AnalysisGuardrails.MAX_SHORT_TEXT);
		assertThat(hypothesis.rationale()).hasSize(AnalysisGuardrails.MAX_LONG_TEXT);
	}

	@Test
	void auditTextDoesNotDependOnTheServerLocale() {
		Locale original = Locale.getDefault();
		try {
			Locale.setDefault(Locale.FRANCE);
			assertThat(guardrails.apply(draft(new Hypothesis("H", 1.5, "", List.of("E1"))), context).adjustments())
				.contains("Clamped confidence 1.50 into [0, 1]");
		}
		finally {
			Locale.setDefault(original);
		}
	}

	@Test
	void rejectsDraftWithoutUsableHypotheses() {
		assertThatExceptionOfType(AnalysisGenerationException.class)
			.isThrownBy(() -> guardrails.apply(draft(new Hypothesis("  ", 0.5, "", List.of())), context))
			.withMessageContaining("no usable hypotheses");
	}

	@Test
	void providesSummaryWhenGeneratorLeftItBlank() {
		AnalysisDraft draft = new AnalysisDraft(" ", List.of(new Hypothesis("H", 0.2, "", List.of())), List.of());

		assertThat(guardrails.apply(draft, context).draft().summary()).contains("1 hypothesis");
	}

	private static AnalysisDraft draft(Hypothesis... hypotheses) {
		return new AnalysisDraft("summary", List.of(hypotheses), List.of());
	}

	private static AnalysisContext context(String... labels) {
		Incident incident = new Incident(UUID.randomUUID(), UUID.randomUUID(), "t", null,
			IncidentSeverity.LOW, IncidentStatus.OPEN, null, T0, T0, null);
		List<ContextSource> sources = new ArrayList<>();
		for (String label : labels) {
			SourceKind kind = label.startsWith("I") ? SourceKind.SIMILAR_INCIDENT : SourceKind.EVIDENCE;
			sources.add(new ContextSource(label, kind, UUID.randomUUID(), "title", "content", T0, null));
		}
		return new AnalysisContext(incident, "svc", sources, T0);
	}

}
