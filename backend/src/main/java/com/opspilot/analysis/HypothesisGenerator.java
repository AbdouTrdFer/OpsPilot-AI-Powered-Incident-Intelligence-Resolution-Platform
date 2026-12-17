package com.opspilot.analysis;

/**
 * Port for anything that turns an {@link AnalysisContext} into candidate hypotheses.
 *
 * <p>Implementations must only cite labels present in the context and must not perform any
 * operational action. They throw {@link AnalysisGenerationException} when they cannot produce a
 * usable draft; the orchestrator then falls back to the deterministic generator.
 */
public interface HypothesisGenerator {

	/** Stable provider identifier recorded in the audit trail, for example {@code rule-based}. */
	String provider();

	/** Model identifier, or {@code null} for deterministic generators. */
	String model();

	/** Version of the prompt or rule set, recorded so results stay reproducible. */
	String promptVersion();

	GenerationResult generate(AnalysisContext context);

}
