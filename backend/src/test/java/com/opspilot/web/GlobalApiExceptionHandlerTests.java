package com.opspilot.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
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
