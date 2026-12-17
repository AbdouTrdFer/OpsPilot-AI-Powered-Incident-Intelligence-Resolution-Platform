package com.opspilot.analysis.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.function.Function;

import org.junit.jupiter.api.Test;

class TfIdfRankerTests {

	private static final List<String> CORPUS = List.of(
		"Database connection pool exhausted causing request timeouts",
		"Disk full on log volume, node evicted pods",
		"Payment provider returned 504 gateway timeout",
		"TLS certificate expired on public ingress");

	@Test
	void ranksMostSimilarDocumentFirst() {
		List<ScoredMatch<String>> matches = TfIdfRanker.rank(
			"requests timing out, connection pool exhausted", CORPUS, Function.identity(), 3, 0.0);

		assertThat(matches).isNotEmpty();
		assertThat(matches.get(0).item()).startsWith("Database connection pool");
		assertThat(matches).isSortedAccordingTo((a, b) -> Double.compare(b.score(), a.score()));
	}

	@Test
	void appliesLimitAndMinimumScore() {
		List<ScoredMatch<String>> matches = TfIdfRanker.rank(
			"gateway timeout from payment provider", CORPUS, Function.identity(), 1, 0.2);

		assertThat(matches).hasSize(1);
		assertThat(matches.get(0).item()).startsWith("Payment provider");
		assertThat(matches.get(0).score()).isBetween(0.2, 1.0);
	}

	@Test
	void identicalTextScoresOne() {
		List<ScoredMatch<String>> matches = TfIdfRanker.rank(
			CORPUS.get(3), CORPUS, Function.identity(), 1, 0.0);

		assertThat(matches.get(0).score()).isCloseTo(1.0, org.assertj.core.data.Offset.offset(1e-9));
	}

	@Test
	void returnsNothingForUnrelatedOrEmptyQueries() {
		assertThat(TfIdfRanker.rank("kafka rebalance storm", CORPUS, Function.identity(), 5, 0.01)).isEmpty();
		assertThat(TfIdfRanker.rank("the and of", CORPUS, Function.identity(), 5, 0.0)).isEmpty();
		assertThat(TfIdfRanker.rank("timeout", List.<String>of(), Function.identity(), 5, 0.0)).isEmpty();
	}

}
