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
class RetrievalApiIntegrationTests {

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
	void returnsSimilarResolvedIncidentWithItsResolution() {
		String marker = "zq" + UUID.randomUUID().toString().substring(0, 6);
		UUID serviceId = api.registerService("Retrieval Service");
		UUID past = api.createIncident(serviceId, "Ledger " + marker + " replication stalled",
			"Replica lag growing on ledger " + marker, "HIGH");
		api.resolveIncident(past, "Restarted replication slot on ledger " + marker);
		UUID current = api.createIncident(serviceId, "Ledger " + marker + " replica lag",
			"Replication stalled again", "HIGH");

		HttpResponse<String> response = api.get("/api/v1/incidents/" + current + "/similar?limit=3");

		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode first = api.json(response).get(0);
		assertThat(first.get("incidentId").asString()).isEqualTo(past.toString());
		assertThat(first.get("resolutionSummary").asString()).contains("replication slot");
		assertThat(first.get("sameService").asBoolean()).isTrue();
		assertThat(first.get("score").asDouble()).isBetween(0.15, 1.0);
	}

	@Test
	void returnsRunbookRecommendations() {
		String marker = "rb" + UUID.randomUUID().toString().substring(0, 6);
		UUID serviceId = api.registerService("Retrieval Service");
		HttpResponse<String> runbook = api.post("/api/v1/runbooks", """
			{"serviceId": "%s", "title": "%s cache stampede", "symptoms": "%s cache misses spike", "steps": "1. Enable request coalescing"}
			""".formatted(serviceId, marker, marker));
		assertThat(runbook.statusCode()).isEqualTo(201);
		UUID incident = api.createIncident(serviceId, marker + " cache misses", "Origin overloaded", "MEDIUM");

		HttpResponse<String> response = api.get("/api/v1/incidents/" + incident + "/runbook-recommendations");

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(api.json(response).get(0).get("runbookId").asString())
			.isEqualTo(api.json(runbook).get("id").asString());
	}

	@Test
	void rejectsOutOfRangeLimit() {
		UUID serviceId = api.registerService("Retrieval Service");
		UUID incident = api.createIncident(serviceId, "Anything", "Anything", "LOW");

		HttpResponse<String> response = api.get("/api/v1/incidents/" + incident + "/similar?limit=0");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("limit must be between 1 and 20");
	}

	@Test
	void returnsNotFoundForUnknownIncident() {
		assertThat(api.get("/api/v1/incidents/" + UUID.randomUUID() + "/similar").statusCode()).isEqualTo(404);
		assertThat(api.get("/api/v1/incidents/" + UUID.randomUUID() + "/runbook-recommendations").statusCode())
			.isEqualTo(404);
	}

}
