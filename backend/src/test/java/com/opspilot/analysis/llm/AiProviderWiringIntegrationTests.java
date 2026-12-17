package com.opspilot.analysis.llm;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.http.HttpResponse;
import java.util.UUID;

import com.opspilot.analysis.IncidentAnalysisService;
import com.opspilot.support.ApiTestClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * End-to-end check that {@code opspilot.ai.provider=anthropic} routes analyses through Claude and
 * that provider failures fall back to the rule-based generator. A local stub replaces the API.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT, properties = {
	"opspilot.ai.provider=anthropic",
	"opspilot.ai.anthropic.max-retries=0",
	"opspilot.ai.anthropic.timeout=5s"
})
class AiProviderWiringIntegrationTests {

	static final StubAnthropicServer STUB = start();

	@AfterAll
	static void stop() {
		STUB.close();
	}

	@DynamicPropertySource
	static void stubUrl(DynamicPropertyRegistry registry) {
		registry.add("opspilot.ai.anthropic.base-url", STUB::baseUrl);
	}

	@LocalServerPort
	int port;

	@Autowired
	ObjectMapper objectMapper;

	@Autowired
	IncidentAnalysisService analyses;

	ApiTestClient api;
	UUID incidentId;

	@BeforeEach
	void setUp() {
		api = new ApiTestClient(port, objectMapper);
		incidentId = api.createIncident(api.registerService("Claude Service"), "Checkout errors",
			"HikariPool timeouts", "HIGH");
		api.post("/api/v1/incidents/" + incidentId + "/evidence",
			"{\"type\": \"LOG\", \"source\": \"loki\", \"content\": \"HikariPool-1 connection timeout\"}");
	}

	@Test
	void usesClaudeWhenEnabled() {
		STUB.respond(200, StubAnthropicServer.message("end_turn", """
			{"summary": "Pool exhaustion.", "hypotheses": [{"statement": "Connection leak", "confidence": 0.7,
			 "rationale": "Pool timeouts", "citations": ["E1", "E42"]}], "nextSteps": []}
			"""));

		HttpResponse<String> response = api.post("/api/v1/incidents/" + incidentId + "/analyses", "");

		assertThat(analyses.activeProvider()).isEqualTo("anthropic");
		JsonNode status = api.json(api.get("/api/v1/analysis/status"));
		assertThat(status.get("aiEnabled").asBoolean()).isTrue();
		assertThat(status.get("model").asString()).isEqualTo("claude-opus-5-5");
		assertThat(status.get("promptVersion").asString()).isEqualTo(AnalysisPrompt.VERSION);
		assertThat(response.statusCode()).isEqualTo(201);
		JsonNode analysis = api.json(response);
		assertThat(analysis.get("provider").asString()).isEqualTo("anthropic");
		assertThat(analysis.get("model").asString()).isEqualTo("claude-opus-5-5");
		assertThat(analysis.get("promptVersion").asString()).isEqualTo(AnalysisPrompt.VERSION);
		assertThat(analysis.get("outcome").asString()).isEqualTo("GENERATED");
		assertThat(analysis.get("inputTokens").asLong()).isEqualTo(1200);
		assertThat(analysis.get("hypotheses").get(0).get("citations").toString()).isEqualTo("[\"E1\"]");
		assertThat(analysis.get("guardrailAdjustments").toString()).contains("E42");
	}

	@Test
	void fallsBackWhenClaudeFails() {
		STUB.respond(529, StubAnthropicServer.error("overloaded_error", "Overloaded"));

		JsonNode analysis = api.json(api.post("/api/v1/incidents/" + incidentId + "/analyses", ""));

		assertThat(analysis.get("outcome").asString()).isEqualTo("FALLBACK");
		assertThat(analysis.get("provider").asString()).isEqualTo("rule-based");
		assertThat(analysis.get("fallbackReason").asString()).isEqualTo("AI provider is temporarily overloaded");
		assertThat(analysis.get("hypotheses").size()).isPositive();
	}

	private static StubAnthropicServer start() {
		try {
			return new StubAnthropicServer();
		}
		catch (IOException exception) {
			throw new UncheckedIOException(exception);
		}
	}

}
