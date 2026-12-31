package com.opspilot.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import com.opspilot.support.ApiTestClient;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class GlobalApiExceptionHandlerIntegrationTests {

	private final HttpClient httpClient = HttpClient.newHttpClient();

	@LocalServerPort
	private int port;

	@Test
	void returnsProblemDetailForMalformedIncidentId() throws Exception {
		HttpResponse<String> response = get("/api/v1/incidents/not-a-uuid");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(type ->
			assertThat(type).contains("application/problem+json"));
		assertThat(response.body()).contains("\"title\":\"Invalid request parameter\"");
		assertThat(response.body()).contains("\"parameter\":\"id\"");
	}

	@Test
	void returnsProblemDetailForUnknownStatusFilter() throws Exception {
		HttpResponse<String> response = get("/api/v1/incidents?status=EXPLODED");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("\"parameter\":\"status\"");
	}

	@Test
	void returnsProblemDetailForMalformedServiceId() throws Exception {
		HttpResponse<String> response = get("/api/v1/services/12345");

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("\"title\":\"Invalid request parameter\"");
	}

	private HttpResponse<String> get(String path) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
			.header("Accept", "application/json")
			.header("Authorization", ApiTestClient.adminAuthorization(port))
			.GET()
			.build();
		return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
	}

}
