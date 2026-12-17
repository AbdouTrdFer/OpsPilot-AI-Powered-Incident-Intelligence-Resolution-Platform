package com.opspilot.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class IncidentAnalysisTests {

	private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");

	@Test
	void feedbackKeepsTheOriginalAuditRecord() {
		IncidentAnalysis analysis = analysis(UUID.randomUUID(), T0);
		AnalysisFeedback feedback = new AnalysisFeedback(FeedbackVerdict.ACCEPTED, "Matched the root cause", T0);

		IncidentAnalysis reviewed = analysis.withFeedback(feedback);

		assertThat(reviewed.feedback()).isEqualTo(feedback);
		assertThat(reviewed.id()).isEqualTo(analysis.id());
		assertThat(reviewed.hypotheses()).isEqualTo(analysis.hypotheses());
		assertThat(reviewed.createdAt()).isEqualTo(T0);
	}

	@Test
	void repositoryListsIncidentAnalysesNewestFirst() {
		InMemoryAnalysisRepository repository = new InMemoryAnalysisRepository();
		UUID incidentId = UUID.randomUUID();
		IncidentAnalysis older = repository.save(analysis(incidentId, T0));
		IncidentAnalysis newer = repository.save(analysis(incidentId, T0.plusSeconds(60)));
		repository.save(analysis(UUID.randomUUID(), T0));

		assertThat(repository.findByIncidentId(incidentId)).containsExactly(newer, older);
		assertThat(repository.findById(older.id())).contains(older);
	}

	@Test
	void nullCollectionsBecomeEmptyLists() {
		Hypothesis hypothesis = new Hypothesis("Connection leak", 0.4, null, null);
		RecommendedStep step = new RecommendedStep("Check pool metrics", null, null);

		assertThat(hypothesis.citations()).isEmpty();
		assertThat(hypothesis.rationale()).isEmpty();
		assertThat(step.citations()).isEmpty();
		assertThat(new AnalysisDraft("summary", null, null).hypotheses()).isEmpty();
	}

	private static IncidentAnalysis analysis(UUID incidentId, Instant createdAt) {
		return new IncidentAnalysis(UUID.randomUUID(), incidentId, "rule-based", null, "rules-v1",
			AnalysisOutcome.GENERATED, null, "summary",
			List.of(new Hypothesis("Connection leak", 0.4, "pool exhausted", List.of("E1"))),
			List.of(new RecommendedStep("Check pool metrics", "confirm saturation", List.of("E1"))),
			List.of(), List.of(), 5, TokenUsage.NONE, createdAt, null);
	}

}
