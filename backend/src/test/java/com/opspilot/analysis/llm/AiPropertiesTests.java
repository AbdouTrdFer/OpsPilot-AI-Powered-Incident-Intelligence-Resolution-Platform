package com.opspilot.analysis.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

class AiPropertiesTests {

	@Test
	void defaultsKeepAnalysisOfflineWithSafeClaudeSettings() {
		AiProperties properties = bind(Map.of());

		assertThat(properties.provider()).isEqualTo(AiProperties.Provider.NONE);
		assertThat(properties.anthropic().model()).isEqualTo("claude-opus-5-5");
		assertThat(properties.anthropic().effort()).isEqualTo("high");
		assertThat(properties.anthropic().timeout()).isEqualTo(Duration.ofSeconds(90));
		assertThat(properties.anthropic().maxConcurrentRequests()).isEqualTo(4);
		assertThat(properties.anthropic().serverSideFallbacks()).isTrue();
		assertThat(properties.anthropic().baseUrl()).isNull();
	}

	@Test
	void bindsOverrides() {
		AiProperties properties = bind(Map.of(
			"opspilot.ai.provider", "anthropic",
			"opspilot.ai.anthropic.model", "claude-sonnet-5-5",
			"opspilot.ai.anthropic.timeout", "30s",
			"opspilot.ai.anthropic.max-tokens", "4000"));

		assertThat(properties.provider()).isEqualTo(AiProperties.Provider.ANTHROPIC);
		assertThat(properties.anthropic().model()).isEqualTo("claude-sonnet-5-5");
		assertThat(properties.anthropic().timeout()).isEqualTo(Duration.ofSeconds(30));
		assertThat(properties.anthropic().maxTokens()).isEqualTo(4000);
	}

	@Test
	void rejectsUnsafeLimits() {
		assertThatThrownBy(() -> bind(Map.of("opspilot.ai.anthropic.max-tokens", "10")))
			.hasRootCauseMessage("opspilot.ai.anthropic.max-tokens must be at least 1024");
	}

	private static AiProperties bind(Map<String, String> values) {
		return new Binder(new MapConfigurationPropertySource(values))
			.bindOrCreate("opspilot.ai", AiProperties.class);
	}

}
