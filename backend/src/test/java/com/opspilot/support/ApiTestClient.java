package com.opspilot.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Small HTTP client for black-box API integration tests.
 *
 * <p>Tests talk to the application through its public HTTP contract, exactly as a dashboard or
 * automation client would. Each helper returns the raw response so assertions can check status
 * codes, headers, and problem details as well as bodies.
 */
public final class ApiTestClient {

	private final HttpClient httpClient = HttpClient.newHttpClient();
	private final ObjectMapper objectMapper;
	private final int port;

	public ApiTestClient(int port, ObjectMapper objectMapper) {
		this.port = port;
		this.objectMapper = objectMapper;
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
		return HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
			.header("Accept", "application/json");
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
