package com.opspilot.analysis.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.opspilot.analysis.AnalysisContext;
import com.opspilot.analysis.AnalysisDraft;
import com.opspilot.analysis.AnalysisGenerationException;
import com.opspilot.analysis.GenerationResult;
import com.opspilot.analysis.HypothesisGenerator;
import com.opspilot.analysis.TokenUsage;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.incident.IncidentStatus;
import org.junit.jupiter.api.Test;

class ConcurrencyLimitedGeneratorTests {

	@Test
	void rejectsCallsBeyondTheLimitAndReleasesPermitsAfterwards() throws Exception {
		CountDownLatch inside = new CountDownLatch(1);
		CountDownLatch release = new CountDownLatch(1);
		ConcurrencyLimitedGenerator limited = new ConcurrencyLimitedGenerator(blocking(inside, release), 1);

		CompletableFuture<GenerationResult> first = CompletableFuture.supplyAsync(() -> limited.generate(context()));
		assertThat(inside.await(5, TimeUnit.SECONDS)).isTrue();

		assertThatExceptionOfType(AnalysisGenerationException.class)
			.isThrownBy(() -> limited.generate(context()))
			.withMessageContaining("at capacity");

		release.countDown();
		assertThat(first.get(5, TimeUnit.SECONDS).draft().summary()).isEqualTo("done");
		assertThat(limited.availablePermits()).isEqualTo(1);
	}

	@Test
	void releasesPermitWhenDelegateFails() {
		HypothesisGenerator failing = generator(() -> {
			throw new AnalysisGenerationException("boom");
		});
		ConcurrencyLimitedGenerator limited = new ConcurrencyLimitedGenerator(failing, 2);

		assertThatExceptionOfType(AnalysisGenerationException.class).isThrownBy(() -> limited.generate(context()));
		assertThat(limited.availablePermits()).isEqualTo(2);
	}

	@Test
	void delegatesIdentity() {
		ConcurrencyLimitedGenerator limited = new ConcurrencyLimitedGenerator(generator(() -> null), 1);

		assertThat(limited.provider()).isEqualTo("stub");
		assertThat(limited.model()).isEqualTo("stub-model");
		assertThat(limited.promptVersion()).isEqualTo("v1");
	}

	private static HypothesisGenerator blocking(CountDownLatch inside, CountDownLatch release) {
		return generator(() -> {
			inside.countDown();
			try {
				release.await(5, TimeUnit.SECONDS);
			}
			catch (InterruptedException exception) {
				Thread.currentThread().interrupt();
			}
			return new GenerationResult(new AnalysisDraft("done", List.of(), List.of()), TokenUsage.NONE);
		});
	}

	private static HypothesisGenerator generator(java.util.function.Supplier<GenerationResult> body) {
		return new HypothesisGenerator() {
			@Override
			public String provider() {
				return "stub";
			}

			@Override
			public String model() {
				return "stub-model";
			}

			@Override
			public String promptVersion() {
				return "v1";
			}

			@Override
			public GenerationResult generate(AnalysisContext context) {
				return body.get();
			}
		};
	}

	private static AnalysisContext context() {
		Instant now = Instant.now();
		return new AnalysisContext(new Incident(UUID.randomUUID(), UUID.randomUUID(), "t", null,
			IncidentSeverity.LOW, IncidentStatus.OPEN, null, now, now, null), "svc", List.of(), now);
	}

}
