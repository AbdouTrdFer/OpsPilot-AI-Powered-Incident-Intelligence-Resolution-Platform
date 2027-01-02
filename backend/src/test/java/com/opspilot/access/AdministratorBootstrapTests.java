package com.opspilot.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.transaction.annotation.Transactional;

/** Starts on its own empty database with no administrator password configured. */
@SpringBootTest(webEnvironment = WebEnvironment.NONE, properties = {
	"spring.datasource.url=jdbc:h2:mem:bootstrap;MODE=Oracle;DB_CLOSE_DELAY=-1",
	"spring.datasource.username=sa",
	"spring.datasource.password=",
	"opspilot.auth.admin.password=",
})
@Transactional
class AdministratorBootstrapTests {

	@Autowired
	private UserService users;

	@Autowired
	private UserRepository repository;

	@Autowired
	private SessionService sessions;

	@Test
	void createsNobodyWithoutAConfiguredPassword() {
		assertThat(repository.findAll()).isEmpty();
	}

	@Test
	void createsTheAdministratorOnceAndKeepsTheirPassword() {
		users.ensureAdministrator("Root", "first-password");
		users.ensureAdministrator("Root", "changed-in-environment");

		assertThat(repository.findAll()).singleElement().satisfies(user -> {
			assertThat(user.username()).isEqualTo("root");
			assertThat(user.role()).isEqualTo(Role.ADMIN);
		});
		assertThat(sessions.signIn("root", "first-password").user().username()).isEqualTo("root");
		assertThatThrownBy(() -> sessions.signIn("root", "changed-in-environment"))
			.isInstanceOf(BadCredentialsException.class);
	}

	@Test
	void restoresAccessWhenNoEnabledAdministratorIsLeft() {
		users.ensureAdministrator("root", "first-password");
		User root = repository.findByUsername("root").orElseThrow();
		repository.save(root.with(Role.VIEWER, false, root.passwordHash()));

		users.ensureAdministrator("root", "recovery-password");

		assertThat(sessions.signIn("root", "recovery-password").user().role()).isEqualTo(Role.ADMIN);
	}

	@Test
	void toleratesAnotherReplicaCreatingTheAdministratorFirst() {
		UserService slower = mock(UserService.class);
		doThrow(new UserConflictException("taken")).when(slower).ensureAdministrator(any(), any());

		assertThatCode(() -> new AdministratorBootstrap(slower, "root", "password").run(null)).doesNotThrowAnyException();
	}

	@Test
	void neverPrintsCredentials() {
		users.ensureAdministrator("root", "first-password");
		SessionService.NewSession session = sessions.signIn("root", "first-password");

		assertThat(session.toString()).doesNotContain(session.token(), session.user().passwordHash());
		assertThat(new AuthController.LoginRequest("root", "first-password").toString()).doesNotContain("first-password");
		assertThat(new UserController.CreateUserRequest("root", null, "first-password", Role.ADMIN).toString())
			.doesNotContain("first-password");
		assertThat(new UserController.UpdateUserRequest(null, null, "first-password").toString())
			.doesNotContain("first-password");
	}

}
