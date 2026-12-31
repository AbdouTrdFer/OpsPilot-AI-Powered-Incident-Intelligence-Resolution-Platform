package com.opspilot.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;

import com.opspilot.persistence.ConcurrentUpdateException;
import com.opspilot.support.ApiTestClient;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class UserAdministrationIntegrationTests {

	@LocalServerPort
	private int port;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private UserRepository users;

	private ApiTestClient admin;
	private String username;

	@BeforeEach
	void setUp() {
		admin = new ApiTestClient(port, objectMapper);
		username = "user-" + UUID.randomUUID().toString().substring(0, 8);
	}

	@Test
	void createsAndListsUsersWithoutExposingPasswords() {
		HttpResponse<String> created = admin.post("/api/v1/users", """
			{"username": "%s", "displayName": " Ada ", "password": "%s", "role": "RESPONDER"}
			""".formatted(username.toUpperCase(), ApiTestClient.USER_PASSWORD));

		assertThat(created.statusCode()).isEqualTo(201);
		JsonNode user = admin.json(created);
		assertThat(created.headers().firstValue("Location")).hasValue("/api/v1/users/" + user.get("id").asString());
		assertThat(user.get("username").asString()).isEqualTo(username);
		assertThat(user.get("displayName").asString()).isEqualTo("Ada");
		assertThat(created.body()).doesNotContainIgnoringCase("password").doesNotContain("bcrypt");

		assertThat(admin.get("/api/v1/users").body()).contains(username).doesNotContain("bcrypt");
	}

	@Test
	void rejectsATakenUsernameInAnyCase() {
		admin.createUser(username, "VIEWER");

		HttpResponse<String> duplicate = admin.post("/api/v1/users", admin.toJson(Map.of(
			"username", username.toUpperCase(), "password", ApiTestClient.USER_PASSWORD, "role", "VIEWER")));

		assertThat(duplicate.statusCode()).isEqualTo(409);
		assertThat(duplicate.body()).contains("already taken");
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"{\"username\":\"ab\",\"password\":\"long-enough-value\",\"role\":\"VIEWER\"}",
		"{\"username\":\"with space\",\"password\":\"long-enough-value\",\"role\":\"VIEWER\"}",
		"{\"username\":\"System\",\"password\":\"long-enough-value\",\"role\":\"VIEWER\"}",
		"{\"username\":\"alert-webhook\",\"password\":\"long-enough-value\",\"role\":\"VIEWER\"}",
		"{\"username\":\"valid-name\",\"password\":\"short\",\"role\":\"VIEWER\"}",
		"{\"username\":\"valid-name\",\"password\":\"long-enough-value\"}",
		"{\"username\":\"valid-name\",\"password\":\"long-enough-value\",\"role\":\"OWNER\"}",
		// 40 characters, but 80 bytes: BCrypt would silently ignore the end of it.
		"{\"username\":\"valid-name\",\"password\":\"éééééééééééééééééééééééééééééééééééééééé\",\"role\":\"VIEWER\"}",
	})
	void rejectsInvalidUsers(String body) {
		HttpResponse<String> response = admin.post("/api/v1/users", body);

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(response.body()).contains("Invalid user request").doesNotContain("long-enough-value", "short\"");
	}

	@Test
	void roleChangesApplyToOpenSessions() {
		UUID id = admin.createUser(username, "VIEWER");
		ApiTestClient user = admin.withToken(admin.signIn(username, ApiTestClient.USER_PASSWORD));
		assertThat(user.post("/api/v1/incidents", "{}").statusCode()).isEqualTo(403);

		assertThat(admin.patch("/api/v1/users/" + id, "{\"role\":\"RESPONDER\"}").statusCode()).isEqualTo(200);

		assertThat(user.post("/api/v1/incidents", "{}").statusCode()).isEqualTo(400);
	}

	@Test
	void disablingAUserEndsTheirSessionsAndBlocksSignIn() {
		UUID id = admin.createUser(username, "RESPONDER");
		ApiTestClient user = admin.withToken(admin.signIn(username, ApiTestClient.USER_PASSWORD));

		assertThat(admin.patch("/api/v1/users/" + id, "{\"enabled\":false}").statusCode()).isEqualTo(200);

		assertThat(user.get("/api/v1/incidents").statusCode()).isEqualTo(401);
		assertThat(login(ApiTestClient.USER_PASSWORD).statusCode()).isEqualTo(401);

		admin.patch("/api/v1/users/" + id, "{\"enabled\":true}");
		assertThat(user.get("/api/v1/incidents").statusCode()).as("old session stays ended").isEqualTo(401);
		assertThat(login(ApiTestClient.USER_PASSWORD).statusCode()).isEqualTo(200);
	}

	@Test
	void aNewPasswordEndsExistingSessions() {
		UUID id = admin.createUser(username, "VIEWER");
		ApiTestClient user = admin.withToken(admin.signIn(username, ApiTestClient.USER_PASSWORD));

		admin.patch("/api/v1/users/" + id, "{\"password\":\"another-throwaway\"}");

		assertThat(user.get("/api/v1/incidents").statusCode()).isEqualTo(401);
		assertThat(login(ApiTestClient.USER_PASSWORD).statusCode()).isEqualTo(401);
		assertThat(login("another-throwaway").statusCode()).isEqualTo(200);
	}

	@Test
	void administratorsCannotLockThemselvesOut() {
		String self = "/api/v1/users/" + admin.json(admin.get("/api/v1/auth/me")).get("id").asString();

		assertThat(admin.patch(self, "{\"enabled\":false}").statusCode()).isEqualTo(409);
		assertThat(admin.patch(self, "{\"role\":\"VIEWER\"}").statusCode()).isEqualTo(409);
	}

	@Test
	void competingChangesAreDetected() {
		UUID id = admin.createUser(username, "VIEWER");
		User readByFirst = users.findById(id).orElseThrow();
		User readBySecond = users.findById(id).orElseThrow();
		users.save(readByFirst.with(Role.RESPONDER, true, readByFirst.passwordHash()));

		assertThatThrownBy(() -> users.save(readBySecond.with(Role.ADMIN, true, readBySecond.passwordHash())))
			.isInstanceOf(ConcurrentUpdateException.class);
		assertThat(users.findById(id).orElseThrow().role()).isEqualTo(Role.RESPONDER);
	}

	private HttpResponse<String> login(String password) {
		return admin.anonymous().post("/api/v1/auth/login",
			admin.toJson(Map.of("username", username, "password", password)));
	}

}
