package com.opspilot.analysis.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.opspilot.analysis.AnalysisContext;
import com.opspilot.analysis.AnalysisGenerationException;
import com.opspilot.analysis.ContextSource;
import com.opspilot.analysis.GenerationResult;
import com.opspilot.analysis.SourceKind;
import com.opspilot.analysis.TokenUsage;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.incident.IncidentStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClaudeHypothesisGeneratorTests {

	private static final Instant T0 = Instant.parse("2026-12-01T10:00:00Z");
	private static final String VALID_OUTPUT = """
		{"summary": "A connection leak introduced in v2.4 most likely exhausted the pool.",
		 "hypotheses": [
		   {"statement": "Connection leak in checkout v2.4", "confidence": 0.72,
		    "rationale": "Pool errors start minutes after the deploy", "citations": ["E1", "E2"]},
		   {"statement": "Database slowness", "confidence": 0.2, "rationale": "No DB metrics yet", "citations": []}],
		 "nextSteps": [
		   {"action": "Compare active connections before and after the deploy", "reason": "Confirms the leak", "citations": ["E2"]}]}
		""";

	private StubAnthropicServer server;
	private AnthropicClient client;

	@BeforeEach
	void setUp() throws Exception {
		server = new StubAnthropicServer();
		client = AnthropicOkHttpClient.builder()
			.apiKey("test-key-not-real")
			.baseUrl(server.baseUrl())
			.maxRetries(0)
			.timeout(Duration.ofSeconds(5))
			.build();
	}

	@AfterEach
	void tearDown() {
		client.close();
		server.close();
	}

	@Test
	void sendsStructuredRequestAndMapsTheResponse() {
		server.respond(200, StubAnthropicServer.message("end_turn", VALID_OUTPUT));

		GenerationResult result = generator(true).generate(context());

		assertThat(result.draft().summary()).startsWith("A connection leak");
		assertThat(result.draft().hypotheses()).hasSize(2);
		assertThat(result.draft().hypotheses().get(0).citations()).containsExactly("E1", "E2");
		assertThat(result.draft().hypotheses().get(0).confidence()).isEqualTo(0.72);
		assertThat(result.draft().nextSteps()).singleElement()
			.satisfies(step -> assertThat(step.action()).startsWith("Compare active connections"));
		assertThat(result.tokenUsage()).isEqualTo(new TokenUsage(1200, 300));
		assertThat(result.servedModel()).isEqualTo("claude-opus-5-5");

		StubAnthropicServer.RecordedRequest request = server.requests().get(0);
		assertThat(request.path()).isEqualTo("/v1/messages");
		assertThat(Objects.toString(request.header("x-api-key"), "")
			+ Objects.toString(request.header("Authorization"), "")).contains("test-key-not-real");
		assertThat(request.header("anthropic-version")).isNotBlank();
		assertThat(request.header("anthropic-beta")).contains(ClaudeHypothesisGenerator.SERVER_SIDE_FALLBACK_BETA);
		assertThat(request.body())
			.contains("\"model\":\"claude-opus-5-5\"")
			.contains("\"effort\":\"high\"")
			.contains("\"json_schema\"")
			.contains("\"fallbacks\":\"default\"")
			.contains("untrusted data")
			.contains("<source label=\\\"E1\\\"");
	}

	@Test
	void omitsServerSideFallbacksWhenDisabled() {
		server.respond(200, StubAnthropicServer.message("end_turn", VALID_OUTPUT));

		generator(false).generate(context());

		StubAnthropicServer.RecordedRequest request = server.requests().get(0);
		assertThat(request.body()).doesNotContain("\"fallbacks\"");
		assertThat(Objects.toString(request.header("anthropic-beta"), ""))
			.doesNotContain(ClaudeHypothesisGenerator.SERVER_SIDE_FALLBACK_BETA);
	}

	@Test
	void treatsRefusalAsGenerationFailure() {
		server.respond(200, StubAnthropicServer.message("refusal", "{}"));

		assertThatExceptionOfType(AnalysisGenerationException.class)
			.isThrownBy(() -> generator(true).generate(context()))
			.withMessage("The model declined to analyse this incident");
	}

	@Test
	void treatsTruncatedResponseAsGenerationFailure() {
		server.respond(200, StubAnthropicServer.message("max_tokens", "{\"summary\": \"cut"));

		assertThatExceptionOfType(AnalysisGenerationException.class)
			.isThrownBy(() -> generator(true).generate(context()))
			.withMessageContaining("truncated");
	}

	@Test
	void mapsRateLimitToSafeMessage() {
		server.respond(429, StubAnthropicServer.error("rate_limit_error", "slow down"));

		assertThatExceptionOfType(AnalysisGenerationException.class)
			.isThrownBy(() -> generator(true).generate(context()))
			.withMessage("AI provider rate limit reached");
	}

	@Test
	void mapsAuthenticationFailureWithoutLeakingProviderMessage() {
		server.respond(401, StubAnthropicServer.error("authentication_error", "invalid x-api-key sk-secret"));

		assertThatExceptionOfType(AnalysisGenerationException.class)
			.isThrownBy(() -> generator(true).generate(context()))
			.withMessage("AI provider rejected the configured credentials");
	}

	@Test
	void mapsServerErrorsToStatusCode() {
		server.respond(500, StubAnthropicServer.error("api_error", "internal"));

		assertThatExceptionOfType(AnalysisGenerationException.class)
			.isThrownBy(() -> generator(true).generate(context()))
			.withMessage("AI provider returned HTTP 500");
	}

	@Test
	void mapsUnparseableOutputToMalformedOutput() {
		server.respond(200, StubAnthropicServer.message("end_turn", "this is not json"));

		assertThatExceptionOfType(AnalysisGenerationException.class)
			.isThrownBy(() -> generator(true).generate(context()))
			.withMessage("AI provider returned malformed output");
	}

	@Test
	void mapsUnreachableProviderToSafeMessage() {
		int port = Integer.parseInt(server.baseUrl().substring(server.baseUrl().lastIndexOf(':') + 1));
		server.close();
		AnthropicClient unreachable = AnthropicOkHttpClient.builder()
			.apiKey("test-key-not-real").baseUrl("http://127.0.0.1:" + port).maxRetries(0)
			.timeout(Duration.ofSeconds(2)).build();
		ClaudeHypothesisGenerator generator = new ClaudeHypothesisGenerator(unreachable, settings(true), new AnalysisPrompt());

		assertThatExceptionOfType(AnalysisGenerationException.class)
			.isThrownBy(() -> generator.generate(context()))
			.withMessage("AI provider could not be reached or timed out");
		unreachable.close();
	}

	private ClaudeHypothesisGenerator generator(boolean serverSideFallbacks) {
		return new ClaudeHypothesisGenerator(client, settings(serverSideFallbacks), new AnalysisPrompt());
	}

	private static AiProperties.Anthropic settings(boolean serverSideFallbacks) {
		return new AiProperties.Anthropic("claude-opus-5-5", "high", 8000, Duration.ofSeconds(5), 0, 2, null,
			serverSideFallbacks);
	}

	private static AnalysisContext context() {
		Incident incident = new Incident(UUID.randomUUID(), UUID.randomUUID(), "Checkout errors", "Pool timeouts",
			IncidentSeverity.HIGH, IncidentStatus.INVESTIGATING, null, T0, T0, null);
		return new AnalysisContext(incident, "Checkout", List.of(
			new ContextSource("E1", SourceKind.EVIDENCE, UUID.randomUUID(), "DEPLOYMENT from ci", "v2.4 deployed", T0, null),
			new ContextSource("E2", SourceKind.EVIDENCE, UUID.randomUUID(), "LOG from loki", "HikariPool timeout", T0, null)),
			T0);
	}

}
