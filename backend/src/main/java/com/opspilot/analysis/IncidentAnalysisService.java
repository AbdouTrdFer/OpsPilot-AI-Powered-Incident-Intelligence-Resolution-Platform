package com.opspilot.analysis;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import com.opspilot.incident.IncidentApplicationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;

/**
 * Orchestrates one analysis run: assemble context, generate with the configured generator, apply
 * guardrails, fall back to the deterministic generator on failure, and store an audit record.
 *
 * <p>The configured generator is the first non-rule-based {@link HypothesisGenerator} bean, if any;
 * otherwise the rule-based generator is used directly. Core incident management never depends on
 * an AI provider being available.
 */
@Service
public class IncidentAnalysisService {

	private static final Logger log = LoggerFactory.getLogger(IncidentAnalysisService.class);

	private final AnalysisContextAssembler contextAssembler;
	private final HypothesisGenerator primaryGenerator;
	private final RuleBasedHypothesisGenerator fallbackGenerator;
	private final AnalysisGuardrails guardrails;
	private final AnalysisRepository repository;
	private final IncidentApplicationService incidents;

	public IncidentAnalysisService(
			AnalysisContextAssembler contextAssembler,
			List<HypothesisGenerator> generators,
			RuleBasedHypothesisGenerator fallbackGenerator,
			AnalysisGuardrails guardrails,
			AnalysisRepository repository,
			IncidentApplicationService incidents) {
		this.contextAssembler = contextAssembler;
		this.fallbackGenerator = fallbackGenerator;
		this.primaryGenerator = generators.stream()
			.filter(generator -> !(generator instanceof RuleBasedHypothesisGenerator))
			.findFirst()
			.orElse(fallbackGenerator);
		this.guardrails = guardrails;
		this.repository = repository;
		this.incidents = incidents;
	}

	public String activeProvider() {
		return primaryGenerator.provider();
	}

	public IncidentAnalysis analyze(UUID incidentId) {
		AnalysisContext context = contextAssembler.assemble(incidentId);
		long started = System.nanoTime();

		HypothesisGenerator usedGenerator = primaryGenerator;
		AnalysisOutcome outcome = AnalysisOutcome.GENERATED;
		String fallbackReason = null;
		GenerationResult result;
		GuardedDraft guarded;
		try {
			result = primaryGenerator.generate(context);
			guarded = guardrails.apply(result.draft(), context);
		}
		catch (RuntimeException failure) {
			if (primaryGenerator == fallbackGenerator) {
				throw failure;
			}
			fallbackReason = safeReason(failure);
			log.warn("Analysis provider '{}' failed for incident {}; using rule-based fallback: {}",
				primaryGenerator.provider(), incidentId, fallbackReason);
			usedGenerator = fallbackGenerator;
			outcome = AnalysisOutcome.FALLBACK;
			result = fallbackGenerator.generate(context);
			guarded = guardrails.apply(result.draft(), context);
		}
		long latencyMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - started);

		IncidentAnalysis analysis = new IncidentAnalysis(
			UUID.randomUUID(),
			incidentId,
			usedGenerator.provider(),
			usedGenerator.model(),
			usedGenerator.promptVersion(),
			outcome,
			fallbackReason,
			guarded.draft().summary(),
			guarded.draft().hypotheses(),
			guarded.draft().nextSteps(),
			context.sources().stream().map(CitedSource::from).toList(),
			guarded.adjustments(),
			latencyMillis,
			result.tokenUsage(),
			Instant.now(),
			null);
		return repository.save(analysis);
	}

	public List<IncidentAnalysis> list(UUID incidentId) {
		incidents.get(incidentId);
		return repository.findByIncidentId(incidentId);
	}

	public IncidentAnalysis get(UUID analysisId) {
		return repository.findById(analysisId).orElseThrow(() -> new AnalysisNotFoundException(analysisId));
	}

	static String safeReason(RuntimeException failure) {
		if (failure instanceof AnalysisGenerationException && failure.getMessage() != null) {
			return failure.getMessage();
		}
		return "Unexpected provider error (" + failure.getClass().getSimpleName() + ")";
	}

}
