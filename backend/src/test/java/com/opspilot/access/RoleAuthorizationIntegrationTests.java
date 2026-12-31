package com.opspilot.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.util.UUID;

import com.opspilot.support.ApiTestClient;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.TestInstance.Lifecycle;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import tools.jackson.databind.ObjectMapper;

/** The permission matrix documented in docs/api-reference.md, checked over HTTP. */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@TestInstance(Lifecycle.PER_CLASS)
class RoleAuthorizationIntegrationTests {

	@LocalServerPort
	private int port;

	@Autowired
	private ObjectMapper objectMapper;

	private ApiTestClient admin;
	private ApiTestClient responder;
	private ApiTestClient viewer;
	private UUID incident;

	@BeforeAll
	void signIn() {
		admin = new ApiTestClient(port, objectMapper);
		responder = admin.asNewUser("RESPONDER");
		viewer = admin.asNewUser("VIEWER");
		incident = admin.createIncident(admin.registerService("Roles"), "Latency", "Slow", "HIGH");
	}

	/** An empty JSON object is invalid for most writes: 400 proves that authorization let it through. */
	@ParameterizedTest(name = "{0} {1}: viewer={2} responder={3} admin={4}")
	@CsvSource({
		"GET,   /api/v1/services,                 200, 200, 200",
		"GET,   /api/v1/incidents,                200, 200, 200",
		"GET,   /api/v1/incidents/{id},           200, 200, 200",
		"GET,   /api/v1/incidents/{id}/events,    200, 200, 200",
		"GET,   /api/v1/incidents/{id}/evidence,  200, 200, 200",
		"GET,   /api/v1/incidents/{id}/analyses,  200, 200, 200",
		"GET,   /api/v1/runbooks,                 200, 200, 200",
		"GET,   /api/v1/auth/me,                  200, 200, 200",
		"POST,  /api/v1/incidents,                403, 400, 400",
		"PATCH, /api/v1/incidents/{id}/status,    403, 400, 400",
		"POST,  /api/v1/incidents/{id}/notes,     403, 400, 400",
		"POST,  /api/v1/incidents/{id}/evidence,  403, 400, 400",
		"POST,  /api/v1/incidents/{id}/analyses,  403, 201, 201",
		"POST,  /api/v1/runbooks,                 403, 400, 400",
		"POST,  /api/v1/services,                 403, 403, 400",
		"GET,   /api/v1/users,                    403, 403, 200",
		"POST,  /api/v1/users,                    403, 403, 400",
		"PATCH, /api/v1/users/{id},               403, 403, 404",
	})
	void enforcesThePermissionMatrix(String method, String path, int asViewer, int asResponder, int asAdmin) {
		assertThat(call(viewer, method, path)).as("viewer").isEqualTo(asViewer);
		assertThat(call(responder, method, path)).as("responder").isEqualTo(asResponder);
		assertThat(call(admin, method, path)).as("admin").isEqualTo(asAdmin);
	}

	private int call(ApiTestClient client, String method, String path) {
		String url = path.replace("{id}", incident.toString());
		HttpResponse<String> response = switch (method) {
			case "GET" -> client.get(url);
			case "POST" -> client.post(url, "{}");
			default -> client.patch(url, "{}");
		};
		if (response.statusCode() == 403) {
			assertThat(client.json(response).get("title").asString()).isEqualTo("Not allowed");
		}
		return response.statusCode();
	}

}
