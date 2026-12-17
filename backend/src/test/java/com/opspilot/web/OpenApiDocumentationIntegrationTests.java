package com.opspilot.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;

import com.opspilot.support.ApiTestClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class OpenApiDocumentationIntegrationTests {

	@LocalServerPort
	private int port;

	@Autowired
	private ObjectMapper objectMapper;

	@Test
	void publishesOpenApiDescriptionForPublicEndpoints() {
		ApiTestClient api = new ApiTestClient(port, objectMapper);

		HttpResponse<String> response = api.get("/v3/api-docs");

		assertThat(response.statusCode()).isEqualTo(200);
		JsonNode document = api.json(response);
		assertThat(document.get("info").get("title").asString()).isEqualTo("OpsPilot API");
		assertThat(document.get("paths").propertyNames()).contains(
			"/api/v1/services",
			"/api/v1/incidents",
			"/api/v1/incidents/{id}/status",
			"/api/v1/incidents/{incidentId}/evidence",
			"/api/v1/runbooks");
	}

}
