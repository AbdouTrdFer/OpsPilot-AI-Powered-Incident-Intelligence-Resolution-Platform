package com.opspilot.incident;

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
class IncidentNotesApiIntegrationTests {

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
	void appendsTrimmedNoteToTimelineWithoutChangingStatus() {
		UUID serviceId = api.registerService("Notes Service");
		UUID incidentId = api.createIncident(serviceId, "Queue backlog", "Consumers lagging", "MEDIUM");

		HttpResponse<String> response = api.post("/api/v1/incidents/" + incidentId + "/notes",
			"{\"note\": \"  Consumer lag started after the 14:00 deploy  \"}");

		assertThat(response.statusCode()).isEqualTo(201);
		JsonNode note = api.json(response);
		assertThat(note.get("type").asString()).isEqualTo("NOTE_ADDED");
		assertThat(note.get("summary").asString()).isEqualTo("Consumer lag started after the 14:00 deploy");
		assertThat(note.get("previousStatus").asString()).isEqualTo("OPEN");
		assertThat(note.get("currentStatus").asString()).isEqualTo("OPEN");

		JsonNode timeline = api.json(api.get("/api/v1/incidents/" + incidentId + "/events"));
		assertThat(timeline).hasSize(2);
		assertThat(timeline.get(1).get("type").asString()).isEqualTo("NOTE_ADDED");
		assertThat(api.json(api.get("/api/v1/incidents/" + incidentId)).get("status").asString()).isEqualTo("OPEN");
	}

	@Test
	void allowsPostResolutionLearningNotes() {
		UUID serviceId = api.registerService("Notes Service");
		UUID incidentId = api.createIncident(serviceId, "Disk full", "Node ran out of disk", "HIGH");
		api.resolveIncident(incidentId, "Rotated logs and raised the disk alert threshold");

		HttpResponse<String> response = api.post("/api/v1/incidents/" + incidentId + "/notes",
			"{\"note\": \"Follow-up: add log retention policy\"}");

		assertThat(response.statusCode()).isEqualTo(201);
		assertThat(api.json(response).get("currentStatus").asString()).isEqualTo("RESOLVED");
	}

	@Test
	void rejectsBlankNote() {
		UUID serviceId = api.registerService("Notes Service");
		UUID incidentId = api.createIncident(serviceId, "Cache misses", "Hit ratio dropped", "LOW");

		HttpResponse<String> response = api.post("/api/v1/incidents/" + incidentId + "/notes", "{\"note\": \"  \"}");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("note is required");
	}

	@Test
	void returnsNotFoundForNoteOnUnknownIncident() {
		HttpResponse<String> response = api.post("/api/v1/incidents/" + UUID.randomUUID() + "/notes",
			"{\"note\": \"orphan\"}");

		assertThat(response.statusCode()).isEqualTo(404);
	}

}
