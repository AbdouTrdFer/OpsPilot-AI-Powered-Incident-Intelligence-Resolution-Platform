package com.opspilot.analysis.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.opspilot.analysis.HypothesisGenerator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Registers the Claude generator only when {@code opspilot.ai.provider=anthropic}.
 *
 * <p>With any other value no AI client is created and analyses use the rule-based generator. The
 * client reads {@code ANTHROPIC_API_KEY} (or another supported credential) from the environment.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix = "opspilot.ai", name = "provider", havingValue = "anthropic")
public class AiProviderConfiguration {

	private static final Logger log = LoggerFactory.getLogger(AiProviderConfiguration.class);

	@Bean(destroyMethod = "close")
	AnthropicClient anthropicClient(AiProperties properties) {
		AiProperties.Anthropic settings = properties.anthropic();
		AnthropicOkHttpClient.Builder builder = AnthropicOkHttpClient.builder()
			.fromEnv()
			.timeout(settings.timeout())
			.maxRetries(settings.maxRetries());
		if (settings.baseUrl() != null && !settings.baseUrl().isBlank()) {
			builder.baseUrl(settings.baseUrl());
		}
		log.info("AI analysis enabled: provider=anthropic model={} effort={} timeout={}",
			settings.model(), settings.effort(), settings.timeout());
		return builder.build();
	}

	@Bean
	HypothesisGenerator claudeHypothesisGenerator(AnthropicClient anthropicClient, AiProperties properties) {
		return new ConcurrencyLimitedGenerator(
			new ClaudeHypothesisGenerator(anthropicClient, properties.anthropic(), new AnalysisPrompt()),
			properties.anthropic().maxConcurrentRequests());
	}

}
