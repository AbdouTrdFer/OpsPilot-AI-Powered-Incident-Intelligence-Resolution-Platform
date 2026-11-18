package com.opspilot;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.opspilot.web.RequestCorrelationFilter;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class OpspilotBackendApplicationTests {

	@LocalServerPort
	private int port;

	@Test
	void healthEndpointReturnsUp() throws IOException, InterruptedException {
		assertHealthEndpoint("/actuator/health");
	}

	@Test
	void readinessProbeReturnsUp() throws IOException, InterruptedException {
		assertHealthEndpoint("/actuator/health/readiness");
	}

	@Test
	void livenessProbeReturnsUp() throws IOException, InterruptedException {
		assertHealthEndpoint("/actuator/health/liveness");
	}

	@Test
	void echoesSafeRequestIdForDistributedTracing() throws IOException, InterruptedException {
		String requestId = "incident-check-42";
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/health"))
			.header(RequestCorrelationFilter.REQUEST_ID_HEADER, requestId)
			.GET()
			.build();

		HttpResponse<String> response = HttpClient.newHttpClient()
			.send(request, HttpResponse.BodyHandlers.ofString());

		assertThat(response.headers().firstValue(RequestCorrelationFilter.REQUEST_ID_HEADER))
			.contains(requestId);
	}

	@Test
	void replacesUnsafeRequestId() throws IOException, InterruptedException {
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/actuator/health"))
			.header(RequestCorrelationFilter.REQUEST_ID_HEADER, "unsafe request id")
			.GET()
			.build();

		HttpResponse<String> response = HttpClient.newHttpClient()
			.send(request, HttpResponse.BodyHandlers.ofString());

		assertThat(response.headers().firstValue(RequestCorrelationFilter.REQUEST_ID_HEADER))
			.hasValueSatisfying(value -> assertThat(value)
				.matches("[0-9a-fA-F-]{36}")
				.isNotEqualTo("unsafe request id"));
	}

	private void assertHealthEndpoint(String path) throws IOException, InterruptedException {
		HttpClient client = HttpClient.newHttpClient();
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
			.GET()
			.build();

		HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.body()).contains("\"status\":\"UP\"");
	}

}
