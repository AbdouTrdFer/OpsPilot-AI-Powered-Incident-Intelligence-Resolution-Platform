package com.opspilot.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.opspilot.incident.EvidenceType;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentNotFoundException;
import com.opspilot.incident.IncidentSeverity;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionOperations;

class IncidentAnalysisServiceTests {

	private final AnalysisFixtures fixtures = new AnalysisFixtures();
	private final InMemoryAnalysisRepository repository = new InMemoryAnalysisRepository();
	private final RuleBasedHypothesisGenerator ruleBased = new RuleBasedHypothesisGenerator();
	private final SimpleMeterRegistry meterRegistry = new SimpleMeterRegistry();

	@Test
	void usesRuleBasedGeneratorWhenNoProviderIsConfigured() {
		IncidentAnalysisService service = service(List.of(ruleBased));
		Incident incident = incidentWithEvidence();

		IncidentAnalysis analysis = service.analyze(incident.id());

		assertThat(service.activeProvider()).isEqualTo("rule-based");
		assertThat(analysis.outcome()).isEqualTo(AnalysisOutcome.GENERATED);
		assertThat(analysis.provider()).isEqualTo("rule-based");
		assertThat(analysis.promptVersion()).isEqualTo(RuleBasedHypothesisGenerator.VERSION);
		assertThat(analysis.sources()).extracting(CitedSource::label).contains("E1");
		assertThat(analysis.hypotheses()).isNotEmpty();
		assertThat(repository.findById(analysis.id())).contains(analysis);
	}

	@Test
	void prefersConfiguredProviderAndAppliesGuardrails() {
		HypothesisGenerator provider = stub("stub-llm", context -> new GenerationResult(
			new AnalysisDraft("LLM summary", List.of(
				new Hypothesis("Connection leak introduced in v2.4", 0.8, "Deploy then pool errors", List.of("E1", "E99"))),
				List.of(new RecommendedStep("Roll back to v2.3", "Regression", List.of("E1")))),
			new TokenUsage(1200, 300)));
		IncidentAnalysisService service = service(List.of(ruleBased, provider));

		IncidentAnalysis analysis = service.analyze(incidentWithEvidence().id());

		assertThat(analysis.provider()).isEqualTo("stub-llm");
		assertThat(analysis.model()).isEqualTo("stub-model");
		assertThat(analysis.outcome()).isEqualTo(AnalysisOutcome.GENERATED);
		assertThat(analysis.hypotheses().get(0).citations()).containsExactly("E1");
		assertThat(analysis.guardrailAdjustments()).anyMatch(a -> a.contains("E99"));
		assertThat(analysis.nextSteps().get(0).reason()).startsWith(AnalysisGuardrails.APPROVAL_PREFIX);
		assertThat(analysis.tokenUsage()).isEqualTo(new TokenUsage(1200, 300));
	}

	@Test
	void fallsBackToRuleBasedGeneratorWhenProviderFails() {
		HypothesisGenerator failing = stub("stub-llm", context -> {
			throw new AnalysisGenerationException("Provider timed out after 30s");
		});
		IncidentAnalysisService service = service(List.of(failing, ruleBased));

		IncidentAnalysis analysis = service.analyze(incidentWithEvidence().id());

		assertThat(analysis.outcome()).isEqualTo(AnalysisOutcome.FALLBACK);
		assertThat(analysis.provider()).isEqualTo("rule-based");
		assertThat(analysis.fallbackReason()).isEqualTo("Provider timed out after 30s");
		assertThat(analysis.hypotheses()).isNotEmpty();
	}

	@Test
	void fallsBackWhenProviderOutputFailsGuardrails() {
		HypothesisGenerator empty = stub("stub-llm", context ->
			new GenerationResult(new AnalysisDraft("nothing", List.of(), List.of()), TokenUsage.NONE));

		IncidentAnalysis analysis = service(List.of(empty, ruleBased)).analyze(incidentWithEvidence().id());

		assertThat(analysis.outcome()).isEqualTo(AnalysisOutcome.FALLBACK);
		assertThat(analysis.fallbackReason()).contains("no usable hypotheses");
	}

	@Test
	void hidesUnexpectedExceptionDetailsInFallbackReason() {
		HypothesisGenerator broken = stub("stub-llm", context -> {
			throw new IllegalStateException("secret internal detail");
		});

		IncidentAnalysis analysis = service(List.of(broken, ruleBased)).analyze(incidentWithEvidence().id());

		assertThat(analysis.fallbackReason())
			.isEqualTo("Unexpected provider error (IllegalStateException)")
			.doesNotContain("secret");
	}

	@Test
	void recordsRunTokenAndFeedbackMetrics() {
		HypothesisGenerator provider = stub("stub-llm", context -> new GenerationResult(
			new AnalysisDraft("s", List.of(new Hypothesis("Leak", 0.5, "", List.of("E1"))), List.of()),
			new TokenUsage(100, 20)));
		HypothesisGenerator failing = stub("stub-llm", context -> {
			throw new AnalysisGenerationException("down");
		});

		IncidentAnalysis generated = service(List.of(provider, ruleBased)).analyze(incidentWithEvidence().id());
		service(List.of(failing, ruleBased)).analyze(incidentWithEvidence().id());
		service(List.of(provider, ruleBased)).recordFeedback(generated.id(), FeedbackVerdict.ACCEPTED, null);

		assertThat(meterRegistry.get("opspilot.analysis.runs").tags("provider", "stub-llm", "outcome", "generated")
			.counter().count()).isEqualTo(1.0);
		assertThat(meterRegistry.get("opspilot.analysis.runs").tags("provider", "rule-based", "outcome", "fallback")
			.counter().count()).isEqualTo(1.0);
		assertThat(meterRegistry.get("opspilot.analysis.tokens").tags("direction", "input").counter().count())
			.isEqualTo(100.0);
		assertThat(meterRegistry.get("opspilot.analysis.latency").tags("provider", "stub-llm").timer().count())
			.isEqualTo(1);
		assertThat(meterRegistry.get("opspilot.analysis.feedback").tags("verdict", "accepted").counter().count())
			.isEqualTo(1.0);
	}

	@Test
	void listsAnalysesForExistingIncidentOnly() {
		IncidentAnalysisService service = service(List.of(ruleBased));
		Incident incident = incidentWithEvidence();
		IncidentAnalysis first = service.analyze(incident.id());

		assertThat(service.list(incident.id())).containsExactly(first);
		assertThatExceptionOfType(IncidentNotFoundException.class).isThrownBy(() -> service.list(UUID.randomUUID()));
		assertThatExceptionOfType(AnalysisNotFoundException.class).isThrownBy(() -> service.get(UUID.randomUUID()));
	}

	private IncidentAnalysisService service(List<HypothesisGenerator> generators) {
		return new IncidentAnalysisService(fixtures.assembler, generators, ruleBased, new AnalysisGuardrails(),
			repository, fixtures.incidents, new AnalysisMetrics(meterRegistry),
			TransactionOperations.withoutTransaction());
	}

	private Incident incidentWithEvidence() {
		Incident incident = fixtures.incidents.create(fixtures.service("Checkout"), "Checkout errors",
			"Requests failing", IncidentSeverity.HIGH);
		fixtures.incidents.addEvidence(incident.id(), EvidenceType.LOG, "loki", "HikariPool connection timeout", null);
		return incident;
	}

	private static HypothesisGenerator stub(String provider, java.util.function.Function<AnalysisContext, GenerationResult> body) {
		AtomicInteger calls = new AtomicInteger();
		return new HypothesisGenerator() {
			@Override
			public String provider() {
				return provider;
			}

			@Override
			public String model() {
				return "stub-model";
			}

			@Override
			public String promptVersion() {
				return "stub-v1";
			}

			@Override
			public GenerationResult generate(AnalysisContext context) {
				calls.incrementAndGet();
				return body.apply(context);
			}
		};
	}

}
