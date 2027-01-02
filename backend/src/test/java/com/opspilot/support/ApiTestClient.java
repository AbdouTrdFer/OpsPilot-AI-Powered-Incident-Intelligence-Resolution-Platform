package com.opspilot.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * Small HTTP client for black-box API integration tests.
 *
 * <p>Tests talk to the application through its public HTTP contract, exactly as a dashboard or
 * automation client would. Each helper returns the raw response so assertions can check status
 * codes, headers, and problem details as well as bodies.
 */
public final class ApiTestClient {

	/** Matches src/test/resources/config/application.properties. */
	public static final String ADMIN_USERNAME = "admin";
	public static final String ADMIN_PASSWORD = "throwaway-test-admin";
	public static final String USER_PASSWORD = "throwaway-test-user";
	public static final String WEBHOOK_TOKEN = "throwaway-test-webhook-token-0123456789";

	/** One session per running application; password hashing is slow on purpose. */
	private static final Map<Integer, String> ADMIN_TOKENS = new ConcurrentHashMap<>();

	private final HttpClient httpClient = HttpClient.newHttpClient();
	private final ObjectMapper objectMapper;
	private final int port;
	private final String token;

	/** Acts as the administrator, who may do everything. */
	public ApiTestClient(int port, ObjectMapper objectMapper) {
		this(port, objectMapper, ADMIN_TOKENS.computeIfAbsent(port, key ->
			new ApiTestClient(port, objectMapper, null).signIn(ADMIN_USERNAME, ADMIN_PASSWORD)));
	}

	private ApiTestClient(int port, ObjectMapper objectMapper, String token) {
		this.port = port;
		this.objectMapper = objectMapper;
		this.token = token;
	}

	/** The same application, called without credentials. */
	public ApiTestClient anonymous() {
		return withToken(null);
	}

	public ApiTestClient withToken(String otherToken) {
		return new ApiTestClient(port, objectMapper, otherToken);
	}

	/** Creates a user with a unique name and the given role, and returns a client signed in as them. */
	public ApiTestClient asNewUser(String role) {
		String username = role.toLowerCase(Locale.ROOT) + "-" + UUID.randomUUID().toString().substring(0, 8);
		createUser(username, role);
		return withToken(signIn(username, USER_PASSWORD));
	}

	/** Creates a user with {@link #USER_PASSWORD} and returns its identifier. */
	public UUID createUser(String username, String role) {
		HttpResponse<String> response = post("/api/v1/users",
			toJson(Map.of("username", username, "password", USER_PASSWORD, "role", role)));
		assertThat(response.statusCode()).isEqualTo(201);
		return UUID.fromString(json(response).get("id").asString());
	}

	/** Signs in and returns the session token. */
	public String signIn(String username, String password) {
		HttpResponse<String> response = post("/api/v1/auth/login",
			toJson(Map.of("username", username, "password", password)));
		assertThat(response.statusCode()).isEqualTo(200);
		return json(response).get("token").asString();
	}

	/** The Authorization header of the administrator, for tests that build their own requests. */
	public static String adminAuthorization(int port) {
		return "Bearer " + new ApiTestClient(port, JsonMapper.shared()).token;
	}

	public HttpResponse<String> get(String path) {
		return send(request(path).GET().build());
	}

	public HttpResponse<String> post(String path, String jsonBody) {
		return send(request(path)
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(jsonBody))
			.build());
	}

	public HttpResponse<String> patch(String path, String jsonBody) {
		return send(request(path)
			.header("Content-Type", "application/json")
			.method("PATCH", HttpRequest.BodyPublishers.ofString(jsonBody))
			.build());
	}

	public HttpResponse<String> put(String path, String jsonBody) {
		return send(request(path)
			.header("Content-Type", "application/json")
			.PUT(HttpRequest.BodyPublishers.ofString(jsonBody))
			.build());
	}

	public HttpResponse<String> delete(String path) {
		return send(request(path).DELETE().build());
	}

	public JsonNode json(HttpResponse<String> response) {
		return objectMapper.readTree(response.body());
	}

	public <T> T read(HttpResponse<String> response, Class<T> type) {
		return objectMapper.readValue(response.body(), type);
	}

	public <T> T read(HttpResponse<String> response, TypeReference<T> type) {
		return objectMapper.readValue(response.body(), type);
	}

	/** Registers a monitored service with a unique name and returns its identifier. */
	public UUID registerService(String namePrefix) {
		HttpResponse<String> response = post("/api/v1/services", """
			{"name": "%s %s", "description": "Registered by an integration test"}
			""".formatted(namePrefix, UUID.randomUUID().toString().substring(0, 8)));
		assertThat(response.statusCode()).isEqualTo(201);
		return UUID.fromString(json(response).get("id").asString());
	}

	/** Creates an incident and returns its identifier. */
	public UUID createIncident(UUID serviceId, String title, String description, String severity) {
		HttpResponse<String> response = post("/api/v1/incidents", objectMapper.writeValueAsString(
			new LinkedHashMap<>(Map.of(
				"serviceId", serviceId.toString(),
				"title", title,
				"description", description,
				"severity", severity))));
		assertThat(response.statusCode()).isEqualTo(201);
		return UUID.fromString(json(response).get("id").asString());
	}

	/** Moves an incident through investigation to resolution. */
	public void resolveIncident(UUID incidentId, String resolutionSummary) {
		assertThat(patch("/api/v1/incidents/" + incidentId + "/status", "{\"status\":\"INVESTIGATING\"}")
			.statusCode()).isEqualTo(200);
		HttpResponse<String> resolved = patch("/api/v1/incidents/" + incidentId + "/status",
			objectMapper.writeValueAsString(Map.of(
				"status", "RESOLVED",
				"resolutionSummary", resolutionSummary)));
		assertThat(resolved.statusCode()).isEqualTo(200);
	}

	public String toJson(Object value) {
		return objectMapper.writeValueAsString(value);
	}

	private HttpRequest.Builder request(String path) {
		HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
			.header("Accept", "application/json");
		return token == null ? request : request.header("Authorization", "Bearer " + token);
	}

	private HttpResponse<String> send(HttpRequest request) {
		try {
			return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
		}
		catch (IOException exception) {
			throw new IllegalStateException("HTTP request failed: " + request.uri(), exception);
		}
		catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("HTTP request interrupted: " + request.uri(), exception);
		}
	}

}
