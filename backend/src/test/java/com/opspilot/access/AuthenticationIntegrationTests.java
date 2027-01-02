package com.opspilot.access;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.opspilot.support.ApiTestClient;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class AuthenticationIntegrationTests {

	@LocalServerPort
	private int port;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private SessionRepository sessions;

	@Autowired
	private JdbcTemplate jdbc;

	private ApiTestClient admin;
	private ApiTestClient anonymous;

	@BeforeEach
	void setUp() {
		admin = new ApiTestClient(port, objectMapper);
		anonymous = admin.anonymous();
	}

	@Test
	void signsInAndIdentifiesTheUser() {
		HttpResponse<String> response = login(" ADMIN ", ApiTestClient.ADMIN_PASSWORD);

		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(response.headers().firstValue("Cache-Control")).hasValueSatisfying(value ->
			assertThat(value).contains("no-store"));
		assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
		JsonNode body = anonymous.json(response);
		assertThat(Instant.parse(body.get("expiresAt").asString())).isAfter(Instant.now());
		assertThat(body.get("user").get("role").asString()).isEqualTo("ADMIN");
		assertThat(response.body()).doesNotContainIgnoringCase("password").doesNotContain("bcrypt");

		JsonNode me = admin.json(admin.withToken(body.get("token").asString()).get("/api/v1/auth/me"));
		assertThat(me.get("username").asString()).isEqualTo("admin");
	}

	@Test
	void doesNotRevealWhetherAUserExists() {
		HttpResponse<String> wrongPassword = login(ApiTestClient.ADMIN_USERNAME, "not the password");
		HttpResponse<String> unknownUser = login("nobody-" + UUID.randomUUID(), "not the password");

		assertThat(wrongPassword.statusCode()).isEqualTo(401);
		assertThat(wrongPassword.body()).contains("Invalid username or password");
		assertThat(unknownUser.statusCode()).isEqualTo(401);
		assertThat(unknownUser.body()).isEqualTo(wrongPassword.body());
	}

	@Test
	void rejectsIncompleteSignIn() {
		assertThat(anonymous.post("/api/v1/auth/login", "{\"username\":\"admin\"}").statusCode()).isEqualTo(400);
		assertThat(anonymous.post("/api/v1/auth/login", "not json").statusCode()).isEqualTo(400);
	}

	@ParameterizedTest
	@ValueSource(strings = {"/api/v1/incidents", "/api/v1/services", "/api/v1/runbooks", "/api/v1/users",
		"/api/v1/auth/me", "/api/v1/does-not-exist", "/somewhere-else"})
	void requiresAuthentication(String path) {
		HttpResponse<String> response = anonymous.get(path);

		assertThat(response.statusCode()).isEqualTo(401);
		assertThat(response.headers().firstValue("WWW-Authenticate")).hasValue("Bearer");
		assertThat(response.headers().firstValue("Content-Type")).hasValueSatisfying(type ->
			assertThat(type).contains("application/problem+json"));
		assertThat(response.headers().firstValue("X-Request-Id")).isPresent();
		assertThat(anonymous.json(response).get("title").asString()).isEqualTo("Authentication required");
	}

	@Test
	void keepsProbesAndApiDescriptionPublic() {
		assertThat(anonymous.get("/actuator/health/readiness").statusCode()).isEqualTo(200);
		assertThat(anonymous.get("/v3/api-docs").statusCode()).isEqualTo(200);
	}

	@Test
	void rejectsUnknownTokens() {
		assertThat(admin.withToken("made-up").get("/api/v1/incidents").statusCode()).isEqualTo(401);
	}

	@Test
	void signingOutEndsTheSessionImmediately() {
		ApiTestClient session = admin.withToken(admin.signIn(ApiTestClient.ADMIN_USERNAME, ApiTestClient.ADMIN_PASSWORD));
		assertThat(session.get("/api/v1/auth/me").statusCode()).isEqualTo(200);

		assertThat(session.post("/api/v1/auth/logout", "").statusCode()).isEqualTo(204);

		assertThat(session.get("/api/v1/auth/me").statusCode()).isEqualTo(401);
		assertThat(admin.get("/api/v1/auth/me").statusCode()).as("other sessions continue").isEqualTo(200);
	}

	@Test
	void expiredSessionsAreRejectedAndRemovedAtTheNextSignIn() {
		UUID userId = admin.createUser("expired-" + UUID.randomUUID().toString().substring(0, 8), "VIEWER");
		String token = "expired-" + UUID.randomUUID();
		sessions.create(SessionService.hash(token), userId, Instant.now().minusSeconds(60), Instant.now().minusSeconds(1));

		assertThat(admin.withToken(token).get("/api/v1/auth/me").statusCode()).isEqualTo(401);

		admin.signIn(ApiTestClient.ADMIN_USERNAME, ApiTestClient.ADMIN_PASSWORD);
		assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM user_sessions WHERE token_hash = ?", Integer.class,
			SessionService.hash(token))).isZero();
	}

	@Test
	void storesNeitherPasswordsNorTokens() {
		String token = admin.signIn(ApiTestClient.ADMIN_USERNAME, ApiTestClient.ADMIN_PASSWORD);

		assertThat(jdbc.queryForList("SELECT token_hash FROM user_sessions", String.class))
			.contains(SessionService.hash(token)).doesNotContain(token);
		assertThat(jdbc.queryForObject("SELECT password_hash FROM app_users WHERE username = 'admin'", String.class))
			.startsWith("{bcrypt}");
	}

	@Test
	void recordsWhoActedOnTheTimeline() {
		UUID incident = admin.createIncident(admin.registerService("Audit"), "Latency", "Slow", "HIGH");
		ApiTestClient responder = admin.asNewUser("RESPONDER");
		String responderName = admin.json(responder.get("/api/v1/auth/me")).get("username").asString();

		responder.post("/api/v1/incidents/" + incident + "/notes", "{\"note\":\"Looking into it\"}");

		JsonNode events = admin.json(admin.get("/api/v1/incidents/" + incident + "/events"));
		assertThat(events.get(0).get("actor").asString()).isEqualTo("admin");
		assertThat(events.get(1).get("actor").asString()).isEqualTo(responderName);
	}

	private HttpResponse<String> login(String username, String password) {
		return anonymous.post("/api/v1/auth/login",
			anonymous.toJson(Map.of("username", username, "password", password)));
	}

}
