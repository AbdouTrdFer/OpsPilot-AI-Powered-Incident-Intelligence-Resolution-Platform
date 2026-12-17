package com.opspilot.analysis.llm;

import java.util.Objects;
import java.util.concurrent.Semaphore;

import com.opspilot.analysis.AnalysisContext;
import com.opspilot.analysis.AnalysisGenerationException;
import com.opspilot.analysis.GenerationResult;
import com.opspilot.analysis.HypothesisGenerator;

/**
 * Bulkhead around a slow, metered generator.
 *
 * <p>At most {@code maxConcurrent} calls run at once. Extra requests do not queue behind slow model
 * calls (which would tie up web threads); they fail fast and the orchestrator serves the
 * rule-based fallback instead. This protects both the application and the provider budget during
 * an incident storm.
 */
public class ConcurrencyLimitedGenerator implements HypothesisGenerator {

	private final HypothesisGenerator delegate;
	private final Semaphore permits;

	public ConcurrencyLimitedGenerator(HypothesisGenerator delegate, int maxConcurrent) {
		this.delegate = Objects.requireNonNull(delegate, "delegate must not be null");
		if (maxConcurrent < 1) {
			throw new IllegalArgumentException("maxConcurrent must be at least 1");
		}
		this.permits = new Semaphore(maxConcurrent);
	}

	@Override
	public String provider() {
		return delegate.provider();
	}

	@Override
	public String model() {
		return delegate.model();
	}

	@Override
	public String promptVersion() {
		return delegate.promptVersion();
	}

	@Override
	public GenerationResult generate(AnalysisContext context) {
		if (!permits.tryAcquire()) {
			throw new AnalysisGenerationException("AI provider is at capacity; served the rule-based analysis instead");
		}
		try {
			return delegate.generate(context);
		}
		finally {
			permits.release();
		}
	}

	int availablePermits() {
		return permits.availablePermits();
	}

}
