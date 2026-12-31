package com.opspilot.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.oracle.OracleContainer;

/**
 * The persistence contract on a real Oracle database. Skipped, and reported as skipped, on machines
 * without Docker; CI always runs it.
 */
@SpringBootTest(webEnvironment = WebEnvironment.NONE)
@Testcontainers(disabledWithoutDocker = true)
class OraclePersistenceTests extends PersistenceContractTests {

	/** Keep in step with the image in compose.yaml. */
	static final String IMAGE = "gvenzl/oracle-free:23.26.4-slim-faststart";

	@Container
	@ServiceConnection
	static final OracleContainer ORACLE = new OracleContainer(IMAGE);

	@Test
	void runsOnRealOracle(@Autowired JdbcTemplate jdbc) {
		String product = jdbc.execute((ConnectionCallback<String>) connection ->
			connection.getMetaData().getDatabaseProductName());

		assertThat(product).isEqualTo("Oracle");
	}

}
