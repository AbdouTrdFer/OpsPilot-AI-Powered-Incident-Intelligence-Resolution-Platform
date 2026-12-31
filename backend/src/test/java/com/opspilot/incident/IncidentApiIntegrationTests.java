package com.opspilot.incident;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.opspilot.support.ApiTestClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class IncidentApiIntegrationTests {

	private final HttpClient httpClient = HttpClient.newHttpClient();

	@LocalServerPort
	private int port;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void createsIncidentForExistingService() throws Exception {
		ServiceApiResponse service = registerService("Payment Service");

		HttpResponse<String> response = postIncident("""
			{
			  "serviceId": "%s",
			  "title": "Payment API returning 500s",
			  "description": "Elevated error rate since 14:02 UTC",
			  "severity": "HIGH"
			}
			""".formatted(service.id()));

		assertThat(response.statusCode()).isEqualTo(201);
		assertThat(response.headers().firstValue("Location")).hasValueSatisfying(location ->
			assertThat(location).matches("/api/v1/incidents/[0-9a-fA-F-]{36}"));

		IncidentApiResponse body = readIncidentResponse(response);
		assertThat(body.id()).isNotNull();
		assertThat(body.serviceId()).isEqualTo(service.id());
		assertThat(body.title()).isEqualTo("Payment API returning 500s");
		assertThat(body.description()).isEqualTo("Elevated error rate since 14:02 UTC");
		assertThat(body.severity()).isEqualTo(IncidentSeverity.HIGH);
		assertThat(body.status()).isEqualTo(IncidentStatus.OPEN);
		assertThat(body.createdAt()).isNotNull();
	}

	@Test
	void retrievesCreatedIncidentWithOpenStatus() throws Exception {
		ServiceApiResponse service = registerService("Checkout Service");
		IncidentApiResponse created = createIncident(service.id(), "Checkout failures", IncidentSeverity.CRITICAL);

		HttpResponse<String> response = getIncident(created.id());

		assertThat(response.statusCode()).isEqualTo(200);
		IncidentApiResponse retrieved = readIncidentResponse(response);
		assertThat(retrieved).isEqualTo(created);
		assertThat(retrieved.status()).isEqualTo(IncidentStatus.OPEN);
	}

	@Test
	void listsIncidentsNewestFirst() throws Exception {
		ServiceApiResponse service = registerService("Search Service");
		IncidentApiResponse first = createIncident(service.id(), "Search latency", IncidentSeverity.MEDIUM);
		IncidentApiResponse second = createIncident(service.id(), "Search outage", IncidentSeverity.CRITICAL);

		HttpRequest request = HttpRequest.newBuilder(incidentUri())
			.header("Accept", "application/json")
			.header("Authorization", ApiTestClient.adminAuthorization(port))
			.GET()
			.build();
		HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(200);
		IncidentPageApiResponse incidents = objectMapper.readValue(response.body(), IncidentPageApiResponse.class);
		assertThat(incidents.content()).extracting(IncidentApiResponse::id)
			.containsSubsequence(second.id(), first.id());
	}

	@Test
	void paginatesAndFiltersIncidentsByService() throws Exception {
		ServiceApiResponse service = registerService("Catalog Service");
		createIncident(service.id(), "Catalog slow", IncidentSeverity.MEDIUM);
		IncidentApiResponse second = createIncident(service.id(), "Catalog unavailable", IncidentSeverity.CRITICAL);
		IncidentApiResponse third = createIncident(service.id(), "Catalog errors", IncidentSeverity.HIGH);

		HttpRequest request = HttpRequest.newBuilder(incidentUri().resolve(
			"/api/v1/incidents?serviceId=" + service.id() + "&page=0&size=2"))
			.header("Accept", "application/json")
			.header("Authorization", ApiTestClient.adminAuthorization(port))
			.GET()
			.build();
		HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(200);
		IncidentPageApiResponse page = objectMapper.readValue(response.body(), IncidentPageApiResponse.class);
		assertThat(page.content()).extracting(IncidentApiResponse::id)
			.containsExactly(third.id(), second.id());
		assertThat(page.page()).isZero();
		assertThat(page.size()).isEqualTo(2);
		assertThat(page.totalElements()).isEqualTo(3);
		assertThat(page.totalPages()).isEqualTo(2);
	}

	@Test
	void rejectsExcessiveIncidentPageSize() throws Exception {
		HttpRequest request = HttpRequest.newBuilder(incidentUri().resolve("/api/v1/incidents?size=101"))
			.header("Accept", "application/json")
			.header("Authorization", ApiTestClient.adminAuthorization(port))
			.GET()
			.build();

		HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("Invalid incident query");
	}

	@Test
	void rejectsIncidentForNonExistentServiceId() throws Exception {
		UUID unknownServiceId = UUID.fromString("00000000-0000-0000-0000-000000000011");

		HttpResponse<String> response = postIncident("""
			{
			  "serviceId": "%s",
			  "title": "Worker failures",
			  "description": "Background jobs are failing",
			  "severity": "MEDIUM"
			}
			""".formatted(unknownServiceId));

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("\"title\":\"Invalid incident service reference\"");
		assertThat(response.body()).contains("\"serviceId\":\"" + unknownServiceId + "\"");
	}

	@Test
	void rejectsBlankTitle() throws Exception {
		ServiceApiResponse service = registerService("Billing Service");

		HttpResponse<String> response = postIncident("""
			{
			  "serviceId": "%s",
			  "title": "   ",
			  "description": "Missing useful title",
			  "severity": "LOW"
			}
			""".formatted(service.id()));

		assertThat(response.statusCode()).isEqualTo(400);
	}

	@Test
	void returnsNotFoundForUnknownIncidentId() throws Exception {
		UUID unknownIncidentId = UUID.fromString("00000000-0000-0000-0000-000000000099");

		HttpResponse<String> response = getIncident(unknownIncidentId);

		assertThat(response.statusCode()).isEqualTo(404);
		assertThat(response.body()).contains("\"title\":\"Incident not found\"");
		assertThat(response.body()).contains("\"incidentId\":\"" + unknownIncidentId + "\"");
	}

	@Test
	void transitionsIncidentThroughInvestigationToResolution() throws Exception {
		ServiceApiResponse service = registerService("Orders Service");
		IncidentApiResponse created = createIncident(service.id(), "Orders delayed", IncidentSeverity.HIGH);

		HttpResponse<String> investigatingResponse = patchStatus(created.id(), """
			{
			  "status": "INVESTIGATING"
			}
			""");
		IncidentApiResponse investigating = readIncidentResponse(investigatingResponse);
		assertThat(investigatingResponse.statusCode()).isEqualTo(200);
		assertThat(investigating.status()).isEqualTo(IncidentStatus.INVESTIGATING);
		assertThat(investigating.updatedAt()).isAfterOrEqualTo(created.updatedAt());
		assertThat(investigating.resolvedAt()).isNull();

		HttpResponse<String> resolvedResponse = patchStatus(created.id(), """
			{
			  "status": "RESOLVED",
			  "resolutionSummary": "  Restarted the stalled consumer group  "
			}
			""");
		IncidentApiResponse resolved = readIncidentResponse(resolvedResponse);
		assertThat(resolvedResponse.statusCode()).isEqualTo(200);
		assertThat(resolved.status()).isEqualTo(IncidentStatus.RESOLVED);
		assertThat(resolved.resolutionSummary()).isEqualTo("Restarted the stalled consumer group");
		assertThat(resolved.resolvedAt()).isNotNull();

		HttpResponse<String> eventsResponse = getIncidentEvents(created.id());
		List<IncidentEventApiResponse> events = objectMapper.readValue(
			eventsResponse.body(),
			objectMapper.getTypeFactory().constructCollectionType(List.class, IncidentEventApiResponse.class));
		assertThat(eventsResponse.statusCode()).isEqualTo(200);
		assertThat(events).extracting(IncidentEventApiResponse::type)
			.containsExactly(
				IncidentEventType.CREATED,
				IncidentEventType.STATUS_CHANGED,
				IncidentEventType.STATUS_CHANGED);
		assertThat(events.get(2).previousStatus()).isEqualTo(IncidentStatus.INVESTIGATING);
		assertThat(events.get(2).currentStatus()).isEqualTo(IncidentStatus.RESOLVED);
		assertThat(events.get(2).summary()).contains("Restarted the stalled consumer group");
	}

	@Test
	void rejectsSkippedStatusTransition() throws Exception {
		ServiceApiResponse service = registerService("Notification Service");
		IncidentApiResponse created = createIncident(service.id(), "Delivery failure", IncidentSeverity.MEDIUM);

		HttpResponse<String> response = patchStatus(created.id(), """
			{
			  "status": "RESOLVED",
			  "resolutionSummary": "Provider recovered"
			}
			""");

		assertThat(response.statusCode()).isEqualTo(409);
		assertThat(response.body()).contains("Invalid incident status transition");
		assertThat(response.body()).contains("\"currentStatus\":\"OPEN\"");
	}

	@Test
	void requiresResolutionSummary() throws Exception {
		ServiceApiResponse service = registerService("Reports Service");
		IncidentApiResponse created = createIncident(service.id(), "Reports unavailable", IncidentSeverity.LOW);
		patchStatus(created.id(), "{\"status\":\"INVESTIGATING\"}");

		HttpResponse<String> response = patchStatus(created.id(), "{\"status\":\"RESOLVED\"}");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("Missing resolution summary");
	}

	private ServiceApiResponse registerService(String name) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(serviceUri())
			.header("Accept", "application/json")
			.header("Authorization", ApiTestClient.adminAuthorization(port))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString("""
				{
				  "name": "%s",
				  "description": "Owned by incident API integration test"
				}
				""".formatted(name)))
			.build();

		HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
		assertThat(response.statusCode()).isEqualTo(201);
		return objectMapper.readValue(response.body(), ServiceApiResponse.class);
	}

	private IncidentApiResponse createIncident(UUID serviceId, String title, IncidentSeverity severity) throws Exception {
		HttpResponse<String> response = postIncident("""
			{
			  "serviceId": "%s",
			  "title": "%s",
			  "description": "Created by an integration test",
			  "severity": "%s"
			}
			""".formatted(serviceId, title, severity));

		assertThat(response.statusCode()).isEqualTo(201);
		return readIncidentResponse(response);
	}

	private HttpResponse<String> postIncident(String body) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(incidentUri())
			.header("Accept", "application/json")
			.header("Authorization", ApiTestClient.adminAuthorization(port))
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(body))
			.build();

		return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> getIncident(UUID id) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(incidentUri().resolve("/api/v1/incidents/" + id))
			.header("Accept", "application/json")
			.header("Authorization", ApiTestClient.adminAuthorization(port))
			.GET()
			.build();

		return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> patchStatus(UUID id, String body) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(incidentUri().resolve("/api/v1/incidents/" + id + "/status"))
			.header("Accept", "application/json")
			.header("Authorization", ApiTestClient.adminAuthorization(port))
			.header("Content-Type", "application/json")
			.method("PATCH", HttpRequest.BodyPublishers.ofString(body))
			.build();

		return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> getIncidentEvents(UUID id) throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(incidentUri().resolve("/api/v1/incidents/" + id + "/events"))
			.header("Accept", "application/json")
			.header("Authorization", ApiTestClient.adminAuthorization(port))
			.GET()
			.build();

		return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
	}

	private IncidentApiResponse readIncidentResponse(HttpResponse<String> response) throws IOException {
		return objectMapper.readValue(response.body(), IncidentApiResponse.class);
	}

	private URI incidentUri() {
		return URI.create("http://localhost:" + port + "/api/v1/incidents");
	}

	private URI serviceUri() {
		return URI.create("http://localhost:" + port + "/api/v1/services");
	}

	private record ServiceApiResponse(UUID id, String name, String description, Instant createdAt) {
	}

	private record IncidentApiResponse(
			UUID id,
			UUID serviceId,
			String title,
			String description,
			IncidentSeverity severity,
			IncidentStatus status,
			String resolutionSummary,
			Instant createdAt,
			Instant updatedAt,
			Instant resolvedAt) {
	}

	private record IncidentEventApiResponse(
			UUID id,
			IncidentEventType type,
			IncidentStatus previousStatus,
			IncidentStatus currentStatus,
			String summary,
			Instant occurredAt) {
	}

	private record IncidentPageApiResponse(
			List<IncidentApiResponse> content,
			int page,
			int size,
			long totalElements,
			int totalPages) {
	}

}
