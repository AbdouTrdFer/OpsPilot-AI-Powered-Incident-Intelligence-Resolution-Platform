package com.opspilot.analysis.retrieval;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Ranks a small in-memory corpus against a query using TF-IDF weighted cosine similarity.
 *
 * <p>This is a deliberately simple, explainable, deterministic baseline for similar-incident and
 * runbook retrieval. It needs no model or extra infrastructure and is suitable for the corpus
 * sizes of the in-memory MVP. It can later be swapped for vector search behind the same callers.
 */
public final class TfIdfRanker {

	private TfIdfRanker() {
	}

	/**
	 * @param query free text to match
	 * @param candidates items to rank
	 * @param textOf extracts the searchable text of each candidate
	 * @param limit maximum number of results
	 * @param minimumScore results below this cosine similarity are dropped
	 * @return matches ordered by descending score; ties keep candidate order
	 */
	public static <T> List<ScoredMatch<T>> rank(
			String query,
			Collection<T> candidates,
			Function<T, String> textOf,
			int limit,
			double minimumScore) {
		if (limit <= 0 || candidates.isEmpty()) {
			return List.of();
		}
		List<String> queryTokens = TextTokenizer.tokenize(query);
		if (queryTokens.isEmpty()) {
			return List.of();
		}

		List<T> items = new ArrayList<>(candidates);
		List<Map<String, Integer>> termCounts = new ArrayList<>(items.size());
		Map<String, Integer> documentFrequency = new HashMap<>();
		for (T item : items) {
			Map<String, Integer> counts = countTerms(TextTokenizer.tokenize(textOf.apply(item)));
			termCounts.add(counts);
			counts.keySet().forEach(term -> documentFrequency.merge(term, 1, Integer::sum));
		}
		Map<String, Integer> queryCounts = countTerms(queryTokens);
		queryCounts.keySet().forEach(term -> documentFrequency.merge(term, 1, Integer::sum));
		int corpusSize = items.size() + 1;

		Map<String, Double> queryVector = weigh(queryCounts, documentFrequency, corpusSize);
		List<ScoredMatch<T>> matches = new ArrayList<>();
		for (int index = 0; index < items.size(); index++) {
			Map<String, Double> documentVector = weigh(termCounts.get(index), documentFrequency, corpusSize);
			double score = cosine(queryVector, documentVector);
			if (score >= minimumScore && score > 0.0) {
				matches.add(new ScoredMatch<>(items.get(index), Math.min(1.0, score)));
			}
		}
		matches.sort(Comparator.comparingDouble((ScoredMatch<T> match) -> match.score()).reversed());
		return matches.size() > limit ? List.copyOf(matches.subList(0, limit)) : List.copyOf(matches);
	}

	private static Map<String, Integer> countTerms(List<String> tokens) {
		Map<String, Integer> counts = new HashMap<>();
		tokens.forEach(token -> counts.merge(token, 1, Integer::sum));
		return counts;
	}

	private static Map<String, Double> weigh(
			Map<String, Integer> counts,
			Map<String, Integer> documentFrequency,
			int corpusSize) {
		Map<String, Double> vector = new HashMap<>();
		counts.forEach((term, count) -> {
			double tf = 1.0 + Math.log(count);
			double idf = Math.log((double) (corpusSize + 1) / (documentFrequency.getOrDefault(term, 0) + 1)) + 1.0;
			vector.put(term, tf * idf);
		});
		return vector;
	}

	private static double cosine(Map<String, Double> left, Map<String, Double> right) {
		if (left.isEmpty() || right.isEmpty()) {
			return 0.0;
		}
		double dot = 0.0;
		for (Map.Entry<String, Double> entry : left.entrySet()) {
			Double other = right.get(entry.getKey());
			if (other != null) {
				dot += entry.getValue() * other;
			}
		}
		return dot == 0.0 ? 0.0 : dot / (norm(left) * norm(right));
	}

	private static double norm(Map<String, Double> vector) {
		double sum = 0.0;
		for (double value : vector.values()) {
			sum += value * value;
		}
		return Math.sqrt(sum);
	}

}
