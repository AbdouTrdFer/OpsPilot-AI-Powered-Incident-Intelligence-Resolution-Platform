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
class AnalysisApiIntegrationTests {

	@LocalServerPort
	private int port;

	@Autowired
	private ObjectMapper objectMapper;

	private ApiTestClient api;

	@BeforeEach
	void setUp() {
		api = new ApiTestClient(port, objectMapper);
	}

	@Test
	void generatesEvidenceBackedAnalysisWithoutAnyAiProvider() {
		UUID serviceId = api.registerService("Analysis Service");
		UUID incidentId = api.createIncident(serviceId, "Checkout requests failing", "Spike in 500s", "CRITICAL");
		api.post("/api/v1/incidents/" + incidentId + "/evidence",
			"{\"type\": \"DEPLOYMENT\", \"source\": \"ci\", \"content\": \"checkout v2.4 deployed\"}");
		api.post("/api/v1/incidents/" + incidentId + "/evidence",
			"{\"type\": \"LOG\", \"source\": \"loki\", \"content\": \"HikariPool-1 connection timeout\"}");

		HttpResponse<String> response = api.post("/api/v1/incidents/" + incidentId + "/analyses", "");

		assertThat(response.statusCode()).isEqualTo(201);
		JsonNode analysis = api.json(response);
		assertThat(response.headers().firstValue("Location"))
			.hasValue("/api/v1/analyses/" + analysis.get("id").asString());
		assertThat(analysis.get("disclaimer").asString()).contains("human validation");
		assertThat(analysis.get("provider").asString()).isEqualTo("rule-based");
		assertThat(analysis.get("outcome").asString()).isEqualTo("GENERATED");
		assertThat(analysis.get("hypotheses").size()).isGreaterThanOrEqualTo(2);
		assertThat(analysis.get("hypotheses").get(0).get("citations").toString()).contains("E");
		assertThat(analysis.get("sources").get(0).get("label").asString()).isEqualTo("E1");
		assertThat(analysis.get("nextSteps").size()).isPositive();
	}

	@Test
	void listsAndRetrievesAnalysesNewestFirst() {
		UUID serviceId = api.registerService("Analysis Service");
		UUID incidentId = api.createIncident(serviceId, "Disk full", "no space left on device", "HIGH");
		String first = api.json(api.post("/api/v1/incidents/" + incidentId + "/analyses", "")).get("id").asString();
		String second = api.json(api.post("/api/v1/incidents/" + incidentId + "/analyses", "")).get("id").asString();

		JsonNode list = api.json(api.get("/api/v1/incidents/" + incidentId + "/analyses"));
		HttpResponse<String> single = api.get("/api/v1/analyses/" + first);

		assertThat(list).hasSize(2);
		assertThat(list.get(0).get("id").asString()).isEqualTo(second);
		assertThat(single.statusCode()).isEqualTo(200);
		assertThat(api.json(single).get("id").asString()).isEqualTo(first);
	}

	@Test
	void returnsNotFoundForUnknownIncidentOrAnalysis() {
		assertThat(api.post("/api/v1/incidents/" + UUID.randomUUID() + "/analyses", "").statusCode()).isEqualTo(404);
		HttpResponse<String> missing = api.get("/api/v1/analyses/" + UUID.randomUUID());
		assertThat(missing.statusCode()).isEqualTo(404);
		assertThat(missing.body()).contains("Analysis not found");
	}

}
