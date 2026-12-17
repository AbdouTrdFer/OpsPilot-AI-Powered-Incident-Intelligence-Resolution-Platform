package com.opspilot.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.UUID;

import com.opspilot.support.ApiTestClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class AnalysisFeedbackApiIntegrationTests {

	@LocalServerPort
	private int port;

	@Autowired
	private ObjectMapper objectMapper;

	private ApiTestClient api;
	private UUID incidentId;
	private String analysisId;

	@BeforeEach
	void setUp() {
		api = new ApiTestClient(port, objectMapper);
		incidentId = api.createIncident(api.registerService("Feedback Service"), "TLS errors",
			"x509 certificate has expired", "HIGH");
		analysisId = api.json(api.post("/api/v1/incidents/" + incidentId + "/analyses", "")).get("id").asString();
	}

	@Test
	void recordsFeedbackOnAnalysisAndTimeline() {
		HttpResponse<String> response = api.put("/api/v1/analyses/" + analysisId + "/feedback",
			"{\"verdict\": \"ACCEPTED\", \"comment\": \"  Certificate had expired  \"}");

		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode feedback = api.json(response).get("feedback");
		assertThat(feedback.get("verdict").asString()).isEqualTo("ACCEPTED");
		assertThat(feedback.get("comment").asString()).isEqualTo("Certificate had expired");
		assertThat(feedback.get("submittedAt").isNull()).isFalse();

		JsonNode timeline = api.json(api.get("/api/v1/incidents/" + incidentId + "/events"));
		JsonNode last = timeline.get(timeline.size() - 1);
		assertThat(last.get("type").asString()).isEqualTo("ANALYSIS_REVIEWED");
		assertThat(last.get("summary").asString()).contains("ACCEPTED");
	}

	@Test
	void latestFeedbackReplacesPreviousVerdict() {
		api.put("/api/v1/analyses/" + analysisId + "/feedback", "{\"verdict\": \"ACCEPTED\"}");
		api.put("/api/v1/analyses/" + analysisId + "/feedback", "{\"verdict\": \"REJECTED\", \"comment\": \"Wrong cause\"}");

		JsonNode analysis = api.json(api.get("/api/v1/analyses/" + analysisId));

		assertThat(analysis.get("feedback").get("verdict").asString()).isEqualTo("REJECTED");
	}

	@Test
	void rejectsMissingOrUnknownVerdict() {
		HttpResponse<String> missing = api.put("/api/v1/analyses/" + analysisId + "/feedback", "{}");
		HttpResponse<String> unknown = api.put("/api/v1/analyses/" + analysisId + "/feedback", "{\"verdict\": \"MAYBE\"}");

		assertThat(missing.statusCode()).isEqualTo(400);
		assertThat(missing.body()).contains("verdict is required");
		assertThat(unknown.statusCode()).isEqualTo(400);
	}

	@Test
	void returnsNotFoundForUnknownAnalysis() {
		HttpResponse<String> response = api.put("/api/v1/analyses/" + UUID.randomUUID() + "/feedback",
			"{\"verdict\": \"ACCEPTED\"}");

		assertThat(response.statusCode()).isEqualTo(404);
	}

}
