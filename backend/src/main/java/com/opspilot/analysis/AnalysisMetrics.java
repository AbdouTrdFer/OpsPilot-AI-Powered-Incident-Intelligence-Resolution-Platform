package com.opspilot.analysis;

import java.time.Duration;
import java.util.Locale;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import org.springframework.stereotype.Component;

/**
 * Micrometer instrumentation for AI-assisted analysis.
 *
 * <ul>
 * <li>{@code opspilot.analysis.runs} - analyses by provider and outcome (generated or fallback)</li>
 * <li>{@code opspilot.analysis.latency} - end-to-end generation latency by provider</li>
 * <li>{@code opspilot.analysis.tokens} - model tokens by provider and direction</li>
 * <li>{@code opspilot.analysis.feedback} - engineer verdicts, the usefulness signal</li>
 * </ul>
 *
 * Tags use bounded values only (no incident identifiers) to keep metric cardinality low.
 */
@Component
public class AnalysisMetrics {

	private final MeterRegistry registry;

	public AnalysisMetrics(MeterRegistry registry) {
		this.registry = registry;
	}

	void recordRun(IncidentAnalysis analysis) {
		Counter.builder("opspilot.analysis.runs")
			.description("Incident analyses by provider and outcome")
			.tag("provider", analysis.provider())
			.tag("outcome", analysis.outcome().name().toLowerCase(Locale.ROOT))
			.register(registry)
			.increment();
		Timer.builder("opspilot.analysis.latency")
			.description("Analysis generation latency")
			.tag("provider", analysis.provider())
			.register(registry)
			.record(Duration.ofMillis(analysis.latencyMillis()));
		recordTokens(analysis.provider(), "input", analysis.tokenUsage().inputTokens());
		recordTokens(analysis.provider(), "output", analysis.tokenUsage().outputTokens());
	}

	void recordFeedback(FeedbackVerdict verdict) {
		Counter.builder("opspilot.analysis.feedback")
			.description("Engineer feedback on analyses")
			.tag("verdict", verdict.name().toLowerCase(Locale.ROOT))
			.register(registry)
			.increment();
	}

	private void recordTokens(String provider, String direction, long tokens) {
		if (tokens > 0) {
			Counter.builder("opspilot.analysis.tokens")
				.description("Model tokens consumed by analyses")
				.baseUnit("tokens")
				.tag("provider", provider)
				.tag("direction", direction)
				.register(registry)
				.increment(tokens);
		}
	}

}
