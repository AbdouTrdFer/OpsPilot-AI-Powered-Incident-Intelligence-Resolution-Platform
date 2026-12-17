package com.opspilot.analysis.retrieval;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Deterministic tokenizer for operational text such as incident titles, log lines, and runbooks.
 *
 * <p>It lower-cases, splits on non-alphanumeric characters, removes common English stop words,
 * and applies a light plural-stripping rule. Numbers are kept because status codes such as
 * {@code 503} or ports are strong signals in incident text.
 */
public final class TextTokenizer {

	private static final Set<String> STOP_WORDS = Set.of(
		"a", "an", "and", "are", "as", "at", "be", "been", "but", "by", "for", "from", "has", "have",
		"in", "into", "is", "it", "its", "of", "on", "or", "since", "that", "the", "their", "then",
		"there", "this", "to", "was", "were", "when", "which", "while", "will", "with", "after",
		"before", "during", "all", "any", "some", "our", "we", "not", "no", "can", "could", "should");

	private TextTokenizer() {
	}

	public static List<String> tokenize(String text) {
		List<String> tokens = new ArrayList<>();
		if (text == null || text.isBlank()) {
			return tokens;
		}
		for (String raw : text.toLowerCase(Locale.ROOT).split("[^a-z0-9]+")) {
			if (raw.length() < 2 || STOP_WORDS.contains(raw)) {
				continue;
			}
			tokens.add(stem(raw));
		}
		return tokens;
	}

	static String stem(String token) {
		if (token.length() > 4 && token.endsWith("ies")) {
			return token.substring(0, token.length() - 3) + "y";
		}
		if (token.length() > 3 && token.endsWith("s") && !token.endsWith("ss") && !token.endsWith("us")) {
			return token.substring(0, token.length() - 1);
		}
		return token;
	}

}
