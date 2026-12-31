package com.opspilot.analysis;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

/**
 * Deterministic, offline hypothesis generator.
 *
 * <p>It recognises common failure signatures in incident text and evidence, recent changes before
 * the incident, and close matches with previously resolved incidents. Confidence is deliberately
 * capped below what a human-verified diagnosis would deserve. This generator is the fallback when
 * no AI provider is configured or the provider fails, so core analysis never depends on an
 * external service.
 */
@Component
public class RuleBasedHypothesisGenerator implements HypothesisGenerator {

	public static final String PROVIDER = "rule-based";
	public static final String VERSION = "rules-v1";

	static final double MAX_CONFIDENCE = 0.65;
	static final Duration RECENT_CHANGE_WINDOW = Duration.ofHours(2);
	static final double SIMILAR_INCIDENT_THRESHOLD = 0.30;
	private static final int MAX_HYPOTHESES = 5;

	private static final List<FailureSignature> SIGNATURES = List.of(
		new FailureSignature("Database connection pool saturation or connection leak",
			List.of("connection pool", "pool exhausted", "hikari", "too many connections", "connection leak"),
			"Inspect active versus maximum pool connections and look for long-running or leaked connections"),
		new FailureSignature("Memory exhaustion in the affected service",
			List.of("outofmemory", "out of memory", "oomkilled", "heap space", "memory limit",
				"gc overhead", "gc pause", "gc_pause", "garbage collection pause"),
			"Check container memory usage, recent heap dumps, and OOM kill events"),
		new FailureSignature("Disk space exhaustion",
			List.of("disk full", "no space left", "disk pressure", "volume full"),
			"Check volume usage and log retention on the affected nodes"),
		new FailureSignature("Expired or invalid TLS certificate",
			List.of("certificate", "x509", "tls handshake", "ssl handshake"),
			"Check certificate expiry dates and the trust chain on the failing endpoint"),
		new FailureSignature("Downstream dependency latency or timeouts",
			List.of("timeout", "timed out", "504", "gateway time", "deadline exceeded"),
			"Trace slow requests to identify which downstream dependency is adding latency"),
		new FailureSignature("DNS resolution failure",
			List.of("nxdomain", "dns", "name resolution", "unknownhost"),
			"Resolve the failing hostname from inside the workload and check recent DNS changes"),
		new FailureSignature("Rate limiting or quota exhaustion",
			List.of("429", "rate limit", "throttl", "quota exceeded"),
			"Compare request volume with provider or gateway limits and check for retry storms"),
		new FailureSignature("Crash-looping or repeatedly restarting workload",
			List.of("crashloop", "back-off restarting", "restart count", "exit code 137",
				"container restarts", "pod restarts", "pods restarting", "restartcount"),
			"Read the previous container logs and termination reason for the restarting pods"));

	@Override
	public String provider() {
		return PROVIDER;
	}

	@Override
	public String model() {
		return null;
	}

	@Override
	public String promptVersion() {
		return VERSION;
	}

	@Override
	public GenerationResult generate(AnalysisContext context) {
		List<Hypothesis> hypotheses = new ArrayList<>();
		List<RecommendedStep> steps = new ArrayList<>();

		addRecentChangeHypothesis(context, hypotheses, steps);
		addSignatureHypotheses(context, hypotheses, steps);
		addSimilarIncidentHypothesis(context, hypotheses, steps);
		addRunbookSteps(context, steps);

		if (hypotheses.isEmpty()) {
			hypotheses.add(new Hypothesis(
				"Insufficient evidence to form a specific root-cause hypothesis",
				0.10,
				"No known failure signature, recent change, or similar resolved incident matched.",
				List.of()));
		}
		if (context.sourcesOf(SourceKind.EVIDENCE).isEmpty()) {
			steps.add(new RecommendedStep(
				"Attach evidence: error logs, key metrics, and deployments in the hour before detection",
				"Analysis quality depends on evidence; none has been recorded yet.",
				List.of()));
		}

		List<Hypothesis> ranked = hypotheses.stream()
			.sorted(Comparator.comparingDouble(Hypothesis::confidence).reversed())
			.limit(MAX_HYPOTHESES)
			.toList();
		String summary = String.format(Locale.ROOT,
				"Rule-based analysis of %d evidence item(s), %d note(s), %d similar incident(s), and %d runbook(s) produced %d hypothesis(es).",
				context.sourcesOf(SourceKind.EVIDENCE).size(),
				context.sourcesOf(SourceKind.NOTE).size(),
				context.sourcesOf(SourceKind.SIMILAR_INCIDENT).size(),
				context.sourcesOf(SourceKind.RUNBOOK).size(),
				ranked.size());
		return new GenerationResult(new AnalysisDraft(summary, ranked, steps), TokenUsage.NONE);
	}

	private void addRecentChangeHypothesis(
			AnalysisContext context, List<Hypothesis> hypotheses, List<RecommendedStep> steps) {
		Instant detectedAt = context.incident().createdAt();
		List<ContextSource> changes = context.sourcesOf(SourceKind.EVIDENCE).stream()
			.filter(source -> source.title().startsWith("DEPLOYMENT") || source.title().startsWith("CONFIG_CHANGE"))
			.filter(source -> source.timestamp() != null
				&& !source.timestamp().isBefore(detectedAt.minus(RECENT_CHANGE_WINDOW))
				&& !source.timestamp().isAfter(detectedAt.plus(Duration.ofMinutes(30))))
			.toList();
		if (changes.isEmpty()) {
			return;
		}
		List<String> labels = changes.stream().map(ContextSource::label).toList();
		hypotheses.add(new Hypothesis(
			"A recent deployment or configuration change introduced a regression",
			Math.min(MAX_CONFIDENCE, 0.45 + 0.05 * (changes.size() - 1)),
			String.format(Locale.ROOT, "%d change(s) were recorded within %d hours of detection: %s.",
				changes.size(), RECENT_CHANGE_WINDOW.toHours(), String.join(", ", labels)),
			labels));
		steps.add(new RecommendedStep(
			"Compare error rate and latency before and after the change; prepare a rollback with the change owner",
			"Changes shortly before detection are the most common cause of new failures.",
			labels));
	}

	private void addSignatureHypotheses(
			AnalysisContext context, List<Hypothesis> hypotheses, List<RecommendedStep> steps) {
		String incidentText = (context.incident().title() + " " + nullToEmpty(context.incident().description()))
			.toLowerCase(Locale.ROOT);
		List<ContextSource> observations = new ArrayList<>(context.sourcesOf(SourceKind.EVIDENCE));
		observations.addAll(context.sourcesOf(SourceKind.NOTE));

		for (FailureSignature signature : SIGNATURES) {
			List<String> citing = observations.stream()
				.filter(source -> signature.matches(source.content()))
				.map(ContextSource::label)
				.toList();
			boolean inIncidentText = signature.matches(incidentText);
			if (citing.isEmpty() && !inIncidentText) {
				continue;
			}
			double confidence = citing.isEmpty()
				? 0.25
				: Math.min(MAX_CONFIDENCE, 0.35 + 0.05 * citing.size());
			String rationale = citing.isEmpty()
				? "Only the incident description mentions this signature; no evidence confirms it yet."
				: "Matching signals found in " + String.join(", ", citing) + ".";
			hypotheses.add(new Hypothesis(signature.cause(), confidence, rationale, citing));
			steps.add(new RecommendedStep(signature.check(), "Confirms or rules out: " + signature.cause(), citing));
		}
	}

	private void addSimilarIncidentHypothesis(
			AnalysisContext context, List<Hypothesis> hypotheses, List<RecommendedStep> steps) {
		context.sourcesOf(SourceKind.SIMILAR_INCIDENT).stream()
			.filter(source -> source.score() != null && source.score() >= SIMILAR_INCIDENT_THRESHOLD)
			.findFirst()
			.ifPresent(source -> {
				hypotheses.add(new Hypothesis(
					"Recurrence of a previously resolved failure: " + source.title(),
					Math.min(MAX_CONFIDENCE, 0.30 + 0.40 * source.score()),
					String.format(Locale.ROOT, "Resolved incident %s is textually similar (score %.2f).",
						source.label(), source.score()),
					List.of(source.label())));
				steps.add(new RecommendedStep(
					"Review how " + source.label() + " was resolved and check whether the same fix applies",
					"Previous resolutions shorten investigation when failures recur.",
					List.of(source.label())));
			});
	}

	private void addRunbookSteps(AnalysisContext context, List<RecommendedStep> steps) {
		context.sourcesOf(SourceKind.RUNBOOK).stream().limit(2).forEach(source -> steps.add(new RecommendedStep(
			"Follow runbook " + source.label() + ": " + source.title(),
			"Runbook symptoms match this incident.",
			List.of(source.label()))));
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value;
	}

	private record FailureSignature(String cause, List<String> keywords, String check) {

		boolean matches(String text) {
			String normalized = text.toLowerCase(Locale.ROOT);
			return keywords.stream().anyMatch(normalized::contains);
		}

	}

}
