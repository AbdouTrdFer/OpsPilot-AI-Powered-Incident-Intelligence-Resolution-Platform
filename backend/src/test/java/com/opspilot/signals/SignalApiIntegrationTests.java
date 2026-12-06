package com.opspilot.signals;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.TestPropertySource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@org.springframework.test.context.ActiveProfiles("test")
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@TestPropertySource(properties = "OPSPILOT_COLLECTOR_API_KEY=test-key")
class SignalApiIntegrationTests {
	private final HttpClient http = HttpClient.newHttpClient();
	@Autowired
	private ObjectMapper mapper;

	@LocalServerPort
	private int port;

	@Test
	void createsDeduplicatesAndReplaysWithoutResolving() throws Exception {
		HttpResponse<String> registration = send("POST", "/api/v1/services", "{\"name\":\"signal-test\"}", null, null);
		assertThat(registration.statusCode()).isEqualTo(201);
		String serviceId = mapper.readTree(registration.body()).get("id").asString();
		String body = """
			{"serviceId":"%s","source":"opspilot-collector","kind":"PROBE_FAILURE",
			"dedupeKey":"http:signal-test","observedAt":"2026-11-29T14:02:11Z",
			"summary":"probe failed","evidence":{"statusCode":503}}
			""".formatted(serviceId);
		HttpResponse<String> first = send("POST", "/api/v1/signals", body, "test-key", "key-" + UUID.randomUUID());
		assertThat(first.statusCode()).isEqualTo(202);
		JsonNode created = mapper.readTree(first.body());
		assertThat(created.get("action").asString()).isEqualTo("CREATED");
		String incidentId = created.get("incidentId").asString();
		String secondKey = "key-" + UUID.randomUUID();
		HttpResponse<String> second = send("POST", "/api/v1/signals", body, "test-key", secondKey);
		assertThat(mapper.readTree(second.body()).get("action").asString()).isEqualTo("EVIDENCE_ADDED");
		HttpResponse<String> replay = send("POST", "/api/v1/signals", body, "test-key", secondKey);
		assertThat(replay.body()).isEqualTo(second.body());
		String recovery = body.replace("PROBE_FAILURE", "RECOVERY");
		assertThat(send("POST", "/api/v1/signals", recovery, "test-key", "key-" + UUID.randomUUID()).statusCode()).isEqualTo(202);
		assertThat(mapper.readTree(send("GET", "/api/v1/incidents/" + incidentId + "/signals", null, null, null).body()).size()).isEqualTo(3);
		assertThat(send("GET", "/api/v1/incidents/" + incidentId, null, null, null).body()).contains("OPEN");
	}

	@Test
	void rejectsMissingKey() throws Exception {
		String body = """
			{"serviceId":"00000000-0000-0000-0000-000000000001","source":"opspilot-collector",
			"kind":"PROBE_FAILURE","dedupeKey":"http:test","observedAt":"2026-11-29T14:02:11Z",
			"summary":"probe failed"}
			""";
		HttpResponse<String> response = send("POST", "/api/v1/signals", body, null, "key-1");
		assertThat(response.statusCode()).isEqualTo(401);
	}

	@Test
	void rejectsInvalidSignalAsProblem() throws Exception {
		HttpResponse<String> response = send("POST", "/api/v1/signals", "{}", "test-key", "key-" + UUID.randomUUID());
		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(value ->
			assertThat(value).contains("application/problem+json"));
	}

	@Test
	void rejectsIdempotencyKeyReusedForDifferentSignal() throws Exception {
		HttpResponse<String> registration = send("POST", "/api/v1/services", "{\"name\":\"replay-test\"}", null, null);
		String serviceId = mapper.readTree(registration.body()).get("id").asString();
		String body = """
			{"serviceId":"%s","source":"opspilot-collector","kind":"PROBE_FAILURE",
			"dedupeKey":"http:replay-test","observedAt":"2026-11-29T14:02:11Z",
			"summary":"probe failed"}
			""".formatted(serviceId);
		String key = "key-" + UUID.randomUUID();
		assertThat(send("POST", "/api/v1/signals", body, "test-key", key).statusCode()).isEqualTo(202);
		HttpResponse<String> conflict = send("POST", "/api/v1/signals", body.replace("probe failed", "probe recovered"), "test-key", key);
		assertThat(conflict.statusCode()).isEqualTo(400);
		assertThat(conflict.body()).contains("Idempotency-Key was already used");
	}

	private HttpResponse<String> send(String method, String path, String body, String key, String idempotencyKey) throws Exception {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
		if (key != null) request.header("X-API-Key", key);
		if (idempotencyKey != null) request.header("Idempotency-Key", idempotencyKey);
		if (body != null) request.header("Content-Type", "application/json");
		request.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body));
		return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
	}
}
