package com.opspilot.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import com.opspilot.persistence.ConcurrentUpdateException;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.MissingServletRequestParameterException;

class GlobalApiExceptionHandlerTests {

	private final GlobalApiExceptionHandler handler = new GlobalApiExceptionHandler();

	@Test
	void missingParameterNamesTheParameter() {
		ResponseEntity<ProblemDetail> response = handler.handleMissingParameter(
			new MissingServletRequestParameterException("limit", "Integer"));

		assertThat(response.getStatusCode().value()).isEqualTo(400);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().getTitle()).isEqualTo("Missing request parameter");
		assertThat(response.getBody().getDetail()).isEqualTo("Parameter 'limit' is required");
		assertThat(response.getBody().getProperties()).containsEntry("parameter", "limit");
	}

	@Test
	void concurrentUpdateAsksTheClientToReload() {
		UUID id = UUID.randomUUID();

		ResponseEntity<ProblemDetail> response = handler.handleConcurrentUpdate(new ConcurrentUpdateException("incident", id));

		assertThat(response.getStatusCode().value()).isEqualTo(409);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().getTitle()).isEqualTo("Concurrent update");
		assertThat(response.getBody().getDetail()).contains("incident was changed by someone else").contains("Reload");
		assertThat(response.getBody().getProperties()).containsEntry("id", id);
	}

	@Test
	void databaseOutageIsReportedAsRetryableWithoutInternals() {
		ResponseEntity<ProblemDetail> response = handler.handleStorageUnavailable(
			new CannotCreateTransactionException("Could not open JDBC Connection to jdbc:oracle:thin:@//db-host:1521"));

		assertThat(response.getStatusCode().value()).isEqualTo(503);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().getTitle()).isEqualTo("Storage unavailable");
		assertThat(response.getBody().getDetail()).doesNotContain("db-host");
	}

	@Test
	void illegalArgumentDoesNotLeakTheExceptionMessage() {
		ResponseEntity<ProblemDetail> response = handler.handleIllegalArgument(
			new IllegalArgumentException("internal detail: table INCIDENTS column X"));

		assertThat(response.getStatusCode().value()).isEqualTo(400);
		assertThat(response.getBody()).isNotNull();
		assertThat(response.getBody().getTitle()).isEqualTo("Invalid request");
		assertThat(response.getBody().getDetail())
			.isEqualTo("The request contains an invalid value")
			.doesNotContain("internal detail");
	}

}
