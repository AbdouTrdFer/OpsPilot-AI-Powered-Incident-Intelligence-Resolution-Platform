package com.opspilot.analysis.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TextTokenizerTests {

	@Test
	void lowerCasesSplitsAndRemovesStopWords() {
		assertThat(TextTokenizer.tokenize("The Payment API is returning HTTP 503 errors"))
			.containsExactly("payment", "api", "returning", "http", "503", "error");
	}

	@Test
	void normalizesSimplePlurals() {
		assertThat(TextTokenizer.tokenize("queries timeouts status class"))
			.containsExactly("query", "timeout", "status", "class");
	}

	@Test
	void handlesNullAndBlankText() {
		assertThat(TextTokenizer.tokenize(null)).isEmpty();
		assertThat(TextTokenizer.tokenize("  -- ")).isEmpty();
	}

}
