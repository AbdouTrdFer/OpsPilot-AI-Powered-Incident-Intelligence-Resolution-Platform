package com.opspilot.incident;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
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
class EvidenceApiIntegrationTests {

	@LocalServerPort
	private int port;

	@Autowired
	private ObjectMapper objectMapper;

	private ApiTestClient api;
	private UUID incidentId;

	@BeforeEach
	void setUp() {
		api = new ApiTestClient(port, objectMapper);
		UUID serviceId = api.registerService("Evidence Service");
		incidentId = api.createIncident(serviceId, "Checkout latency", "p99 above 3s", "HIGH");
	}

	@Test
	void recordsEvidenceAndListsItInObservationOrder() {
		Instant deployTime = Instant.now().minus(30, ChronoUnit.MINUTES);
		HttpResponse<String> metric = addEvidence("""
			{"type": "METRIC", "source": " grafana ", "content": "checkout p99 latency 3.8s"}
			""");
		HttpResponse<String> deploy = addEvidence("""
			{"type": "DEPLOYMENT", "source": "ci", "content": "checkout v2.14.0 deployed", "observedAt": "%s"}
			""".formatted(deployTime));

		assertThat(metric.statusCode()).isEqualTo(201);
		assertThat(metric.headers().firstValue("Location")).hasValueSatisfying(location ->
			assertThat(location).startsWith("/api/v1/incidents/" + incidentId + "/evidence/"));
		assertThat(api.json(metric).get("source").asString()).isEqualTo("grafana");
		assertThat(deploy.statusCode()).isEqualTo(201);

		JsonNode evidence = api.json(api.get("/api/v1/incidents/" + incidentId + "/evidence"));
		assertThat(evidence).hasSize(2);
		assertThat(evidence.get(0).get("type").asString()).isEqualTo("DEPLOYMENT");
		assertThat(evidence.get(1).get("type").asString()).isEqualTo("METRIC");
	}

	@Test
	void notesEvidenceOnIncidentTimeline() {
		addEvidence("{\"type\": \"LOG\", \"source\": \"loki\", \"content\": \"Connection pool exhausted\"}");

		JsonNode timeline = api.json(api.get("/api/v1/incidents/" + incidentId + "/events"));
		assertThat(timeline.get(timeline.size() - 1).get("type").asString()).isEqualTo("EVIDENCE_ADDED");
		assertThat(timeline.get(timeline.size() - 1).get("summary").asString())
			.isEqualTo("Evidence added: LOG from loki");
	}

	@Test
	void rejectsEvidenceObservedInTheFuture() {
		HttpResponse<String> response = addEvidence("""
			{"type": "ALERT", "content": "future alert", "observedAt": "%s"}
			""".formatted(Instant.now().plus(1, ChronoUnit.DAYS)));

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("observedAt must not be in the future");
	}

	@Test
	void rejectsUnknownEvidenceType() {
		HttpResponse<String> response = addEvidence("{\"type\": \"RUMOUR\", \"content\": \"someone said\"}");

		assertThat(response.statusCode()).isEqualTo(400);
	}

	@Test
	void rejectsMissingContent() {
		HttpResponse<String> response = addEvidence("{\"type\": \"LOG\"}");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("content is required");
	}

	@Test
	void returnsNotFoundForUnknownIncident() {
		HttpResponse<String> response = api.get("/api/v1/incidents/" + UUID.randomUUID() + "/evidence");

		assertThat(response.statusCode()).isEqualTo(404);
	}

	private HttpResponse<String> addEvidence(String body) {
		return api.post("/api/v1/incidents/" + incidentId + "/evidence", body);
	}

}
