package com.opspilot.access;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** Creates the first administrator from the environment before the application accepts traffic. */
@Component
class AdministratorBootstrap implements ApplicationRunner {

	private static final Logger log = LoggerFactory.getLogger(AdministratorBootstrap.class);

	private final UserService users;
	private final String username;
	private final String password;

	AdministratorBootstrap(
			UserService users,
			@Value("${opspilot.auth.admin.username:admin}") String username,
			@Value("${opspilot.auth.admin.password:}") String password) {
		this.users = users;
		this.username = username;
		this.password = password;
	}

	@Override
	public void run(ApplicationArguments arguments) {
		try {
			users.ensureAdministrator(username, password);
		}
		catch (UserConflictException exception) {
			log.info("Another replica created the administrator first");
		}
	}

}
