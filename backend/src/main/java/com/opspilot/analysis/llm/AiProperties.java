package com.opspilot.analysis.llm;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * AI provider settings, bound from {@code opspilot.ai.*}.
 *
 * <p>The provider is {@code none} by default, so OpsPilot runs fully offline with the rule-based
 * generator. The Anthropic API key is deliberately not a property: the SDK reads
 * {@code ANTHROPIC_API_KEY} from the environment so the key never appears in configuration files,
 * actuator output, or logs.
 */
@ConfigurationProperties(prefix = "opspilot.ai")
public record AiProperties(
		@DefaultValue("none") Provider provider,
		@DefaultValue Anthropic anthropic) {

	public enum Provider {
		NONE,
		ANTHROPIC
	}

	/**
	 * @param model Claude model identifier
	 * @param effort reasoning effort: low, medium, high, xhigh, or max
	 * @param maxTokens upper bound on generated tokens per analysis
	 * @param timeout per-request timeout; the analysis falls back when it is exceeded
	 * @param maxRetries SDK retries for retryable errors such as rate limits and overload
	 * @param maxConcurrentRequests concurrent provider calls before new requests fall back
	 * @param baseUrl optional API base URL, for example a test stub or gateway
	 * @param serverSideFallbacks let the API retry a refused request on a fallback model
	 */
	public record Anthropic(
			@DefaultValue("claude-opus-5-5") String model,
			@DefaultValue("high") String effort,
			@DefaultValue("8000") long maxTokens,
			@DefaultValue("90s") Duration timeout,
			@DefaultValue("2") int maxRetries,
			@DefaultValue("4") int maxConcurrentRequests,
			String baseUrl,
			@DefaultValue("true") boolean serverSideFallbacks) {

		public Anthropic {
			if (maxTokens < 1024) {
				throw new IllegalArgumentException("opspilot.ai.anthropic.max-tokens must be at least 1024");
			}
			if (maxConcurrentRequests < 1) {
				throw new IllegalArgumentException("opspilot.ai.anthropic.max-concurrent-requests must be at least 1");
			}
		}

	}

}
