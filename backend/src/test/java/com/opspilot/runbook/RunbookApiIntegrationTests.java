package com.opspilot.runbook;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
class RunbookApiIntegrationTests {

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
	void createsAndRetrievesServiceRunbook() {
		UUID serviceId = api.registerService("Runbook Service");

		HttpResponse<String> created = api.post("/api/v1/runbooks", """
			{
			  "serviceId": "%s",
			  "title": "Payment provider timeouts",
			  "symptoms": "HTTP 504 from provider gateway",
			  "steps": "1. Check provider status page\\n2. Enable fallback provider",
			  "tags": ["Payments", "timeout"]
			}
			""".formatted(serviceId));

		assertThat(created.statusCode()).isEqualTo(201);
		JsonNode body = api.json(created);
		assertThat(body.get("tags").toString()).isEqualTo("[\"payments\",\"timeout\"]");
		assertThat(created.headers().firstValue("Location"))
			.hasValue("/api/v1/runbooks/" + body.get("id").asString());

		HttpResponse<String> fetched = api.get("/api/v1/runbooks/" + body.get("id").asString());
		assertThat(fetched.statusCode()).isEqualTo(200);
		assertThat(api.json(fetched).get("title").asString()).isEqualTo("Payment provider timeouts");
	}

	@Test
	void listsServiceAndGlobalRunbooksForAService() {
		UUID serviceId = api.registerService("Runbook Service");
		UUID otherServiceId = api.registerService("Other Runbook Service");
		String scoped = createRunbook(serviceId, "Scoped runbook " + UUID.randomUUID(), List.of("scoped"));
		String global = createRunbook(null, "Global runbook " + UUID.randomUUID(), List.of("global"));
		String other = createRunbook(otherServiceId, "Other runbook " + UUID.randomUUID(), List.of());

		List<String> ids = ids(api.get("/api/v1/runbooks?serviceId=" + serviceId));

		assertThat(ids).contains(scoped, global).doesNotContain(other);
	}

	@Test
	void filtersRunbooksByTagCaseInsensitively() {
		String tag = "tag-" + UUID.randomUUID().toString().substring(0, 8);
		String tagged = createRunbook(null, "Tagged runbook", List.of(tag));
		createRunbook(null, "Untagged runbook", List.of());

		List<String> ids = ids(api.get("/api/v1/runbooks?tag=" + tag.toUpperCase()));

		assertThat(ids).containsExactly(tagged);
	}

	@Test
	void revisesRunbook() {
		String id = createRunbook(null, "Old title", List.of());

		HttpResponse<String> revised = api.put("/api/v1/runbooks/" + id, """
			{"title": "New title", "steps": "1. Updated step", "tags": ["revised"]}
			""");

		assertThat(revised.statusCode()).isEqualTo(200);
		JsonNode body = api.json(revised);
		assertThat(body.get("title").asString()).isEqualTo("New title");
		assertThat(body.get("updatedAt").asString()).isNotEqualTo(body.get("createdAt").asString());
	}

	@Test
	void rejectsRunbookForUnknownService() {
		HttpResponse<String> response = api.post("/api/v1/runbooks", """
			{"serviceId": "%s", "title": "Orphan", "steps": "1. nothing"}
			""".formatted(UUID.randomUUID()));

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("Invalid runbook service reference");
	}

	@Test
	void rejectsRunbookWithoutSteps() {
		HttpResponse<String> response = api.post("/api/v1/runbooks", "{\"title\": \"No steps\"}");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("steps is required");
	}

	@Test
	void returnsNotFoundForUnknownRunbook() {
		assertThat(api.get("/api/v1/runbooks/" + UUID.randomUUID()).statusCode()).isEqualTo(404);
	}

	private String createRunbook(UUID serviceId, String title, List<String> tags) {
		Map<String, Object> body = new HashMap<>();
		body.put("serviceId", serviceId);
		body.put("title", title);
		body.put("steps", "1. Investigate");
		body.put("tags", tags);
		HttpResponse<String> response = api.post("/api/v1/runbooks", api.toJson(body));
		assertThat(response.statusCode()).isEqualTo(201);
		return api.json(response).get("id").asString();
	}

	private List<String> ids(HttpResponse<String> response) {
		assertThat(response.statusCode()).isEqualTo(200);
		List<String> ids = new ArrayList<>();
		api.json(response).forEach(node -> ids.add(node.get("id").asString()));
		return ids;
	}

}
