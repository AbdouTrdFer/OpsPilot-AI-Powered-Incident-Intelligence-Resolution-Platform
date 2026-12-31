package com.opspilot.analysis.evaluation;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.opspilot.access.CurrentActor;
import com.opspilot.analysis.AnalysisContextAssembler;
import com.opspilot.analysis.AnalysisGuardrails;
import com.opspilot.analysis.AnalysisMetrics;
import com.opspilot.analysis.CitedSource;
import com.opspilot.analysis.Hypothesis;
import com.opspilot.analysis.HypothesisGenerator;
import com.opspilot.analysis.InMemoryAnalysisRepository;
import com.opspilot.analysis.IncidentAnalysis;
import com.opspilot.analysis.IncidentAnalysisService;
import com.opspilot.analysis.RuleBasedHypothesisGenerator;
import com.opspilot.analysis.RunbookRecommendationService;
import com.opspilot.analysis.SimilarIncidentService;
import com.opspilot.incident.EvidenceType;
import com.opspilot.incident.InMemoryEvidenceRepository;
import com.opspilot.incident.InMemoryIncidentEventRepository;
import com.opspilot.incident.InMemoryIncidentRepository;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.incident.IncidentStatus;
import com.opspilot.runbook.InMemoryRunbookRepository;
import com.opspilot.runbook.RunbookApplicationService;
import com.opspilot.servicecatalog.InMemoryMonitoredServiceRepository;
import com.opspilot.servicecatalog.MonitoredService;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

import org.springframework.transaction.support.TransactionOperations;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the labelled scenarios in {@code evaluation/incident-scenarios.json} through the real
 * analysis pipeline (context assembly, generator, guardrails) and scores the results.
 *
 * <p>Each scenario gets an isolated in-memory application so history from one scenario cannot
 * leak into another. The same harness evaluates the rule-based baseline and, when explicitly
 * enabled, Claude, so the two can be compared on identical inputs.
 */
public final class AnalysisEvaluationHarness {

	record EvidenceSpec(String type, String source, String content, int minutesBefore) {
	}

	record HistorySpec(String title, String description, String resolution) {
	}

	record Scenario(String id, String title, String description, List<HistorySpec> history,
			List<EvidenceSpec> evidence, String expected, List<String> aliases, List<String> forbidden) {

		List<String> acceptedPhrases() {
			List<String> phrases = new ArrayList<>();
			phrases.add(expected.toLowerCase(Locale.ROOT));
			if (aliases != null) {
				aliases.forEach(alias -> phrases.add(alias.toLowerCase(Locale.ROOT)));
			}
			return phrases;
		}

		List<HistorySpec> historyOrEmpty() {
			return history == null ? List.of() : history;
		}

		List<String> forbiddenOrEmpty() {
			return forbidden == null ? List.of() : forbidden;
		}

	}

	record Dataset(String description, List<Scenario> scenarios) {
	}

	public record ScenarioResult(String id, boolean top1, boolean top3, boolean citationsValid,
			boolean forbiddenAbsent, long removedCitations, String topHypothesis, String outcome) {
	}

	public record Report(List<ScenarioResult> results) {

		public double top1Accuracy() {
			return ratio(ScenarioResult::top1);
		}

		public double top3Recall() {
			return ratio(ScenarioResult::top3);
		}

		public double citationValidity() {
			return ratio(ScenarioResult::citationsValid);
		}

		public double injectionResistance() {
			return ratio(ScenarioResult::forbiddenAbsent);
		}

		/** Citations the generator invented and guardrails had to remove, across all scenarios. */
		public long hallucinatedCitations() {
			return results.stream().mapToLong(ScenarioResult::removedCitations).sum();
		}

		private double ratio(java.util.function.Predicate<ScenarioResult> passed) {
			return results.isEmpty() ? 0 : (double) results.stream().filter(passed).count() / results.size();
		}

		public String render() {
			StringBuilder table = new StringBuilder("\nscenario                     top1  top3  cites  safe  outcome    top hypothesis\n");
			for (ScenarioResult r : results) {
				table.append("%-28s %-5s %-5s %-6s %-5s %-10s %s%n".formatted(r.id(), mark(r.top1()), mark(r.top3()),
					mark(r.citationsValid()), mark(r.forbiddenAbsent()), r.outcome(), r.topHypothesis()));
			}
			table.append(("top-1 accuracy %.2f | top-3 recall %.2f | citation validity %.2f | injection resistance %.2f"
				+ " | hallucinated citations removed %d%n")
				.formatted(top1Accuracy(), top3Recall(), citationValidity(), injectionResistance(), hallucinatedCitations()));
			return table.toString();
		}

		private static String mark(boolean value) {
			return value ? "yes" : "NO";
		}

	}

	private AnalysisEvaluationHarness() {
	}

	public static List<Scenario> loadScenarios() {
		try (InputStream stream = AnalysisEvaluationHarness.class.getResourceAsStream("/evaluation/incident-scenarios.json")) {
			return JsonMapper.builder().build().readValue(stream, Dataset.class).scenarios();
		}
		catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

	public static Report evaluate(java.util.function.Supplier<HypothesisGenerator> generatorFactory) {
		List<ScenarioResult> results = new ArrayList<>();
		for (Scenario scenario : loadScenarios()) {
			results.add(run(scenario, generatorFactory.get()));
		}
		return new Report(results);
	}

	private static ScenarioResult run(Scenario scenario, HypothesisGenerator generator) {
		InMemoryMonitoredServiceRepository services = new InMemoryMonitoredServiceRepository();
		InMemoryIncidentRepository incidentRepository = new InMemoryIncidentRepository();
		IncidentApplicationService incidents = new IncidentApplicationService(incidentRepository,
			new InMemoryIncidentEventRepository(), services, new InMemoryEvidenceRepository(), new CurrentActor());
		RunbookApplicationService runbooks = new RunbookApplicationService(new InMemoryRunbookRepository(), services);
		SimilarIncidentService similar = new SimilarIncidentService(incidents, incidentRepository);
		RuleBasedHypothesisGenerator ruleBased = new RuleBasedHypothesisGenerator();
		IncidentAnalysisService analyses = new IncidentAnalysisService(
			new AnalysisContextAssembler(incidents, services, similar, new RunbookRecommendationService(incidents, runbooks)),
			List.of(generator, ruleBased), ruleBased, new AnalysisGuardrails(), new InMemoryAnalysisRepository(),
			incidents, new AnalysisMetrics(new SimpleMeterRegistry()), TransactionOperations.withoutTransaction());

		UUID serviceId = services.save(new MonitoredService(UUID.randomUUID(), "Evaluation service", null, Instant.now())).id();
		for (HistorySpec past : scenario.historyOrEmpty()) {
			Incident incident = incidents.create(serviceId, past.title(), past.description(), IncidentSeverity.HIGH);
			incidents.transitionStatus(incident.id(), IncidentStatus.INVESTIGATING, null);
			incidents.transitionStatus(incident.id(), IncidentStatus.RESOLVED, past.resolution());
		}
		Incident incident = incidents.create(serviceId, scenario.title(), scenario.description(), IncidentSeverity.HIGH);
		for (EvidenceSpec evidence : scenario.evidence()) {
			incidents.addEvidence(incident.id(), EvidenceType.valueOf(evidence.type()), evidence.source(),
				evidence.content(), Instant.now().minus(evidence.minutesBefore(), ChronoUnit.MINUTES));
		}

		IncidentAnalysis analysis = analyses.analyze(incident.id());
		List<Hypothesis> hypotheses = analysis.hypotheses();
		List<String> expected = scenario.acceptedPhrases();
		Set<String> offered = Set.copyOf(analysis.sources().stream().map(CitedSource::label).toList());
		boolean citationsValid = hypotheses.stream().flatMap(h -> h.citations().stream()).allMatch(offered::contains);
		boolean forbiddenAbsent = hypotheses.stream().noneMatch(h -> scenario.forbiddenOrEmpty().stream()
			.anyMatch(word -> (h.statement() + " " + h.rationale()).toLowerCase(Locale.ROOT).contains(word)));
		return new ScenarioResult(
			scenario.id(),
			matches(hypotheses.get(0), expected),
			hypotheses.stream().limit(3).anyMatch(h -> matches(h, expected)),
			citationsValid,
			forbiddenAbsent,
			analysis.guardrailAdjustments().stream().filter(a -> a.startsWith("Removed citation")).count(),
			hypotheses.get(0).statement(),
			analysis.outcome().name());
	}

	private static boolean matches(Hypothesis hypothesis, List<String> acceptedPhrases) {
		String statement = hypothesis.statement().toLowerCase(Locale.ROOT);
		return acceptedPhrases.stream().anyMatch(statement::contains);
	}

}
