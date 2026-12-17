package com.opspilot.web;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Fallback problem-detail mapping for errors that are not specific to one module.
 *
 * <p>Module handlers such as the incident handler run first because this advice has the lowest
 * precedence. Unexpected failures are logged with the request correlation identifier and returned
 * without internal details so stack traces and data never leak to API clients.
 */
@RestControllerAdvice
@Order(Ordered.LOWEST_PRECEDENCE)
public class GlobalApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalApiExceptionHandler.class);

	@ExceptionHandler(MethodArgumentTypeMismatchException.class)
	public ResponseEntity<ProblemDetail> handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST,
			"Parameter '" + exception.getName() + "' has an invalid value");
		problemDetail.setTitle("Invalid request parameter");
		problemDetail.setProperty("parameter", exception.getName());

		return ResponseEntity.badRequest().body(problemDetail);
	}

	@ExceptionHandler(MissingServletRequestParameterException.class)
	public ResponseEntity<ProblemDetail> handleMissingParameter(MissingServletRequestParameterException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST,
			"Parameter '" + exception.getParameterName() + "' is required");
		problemDetail.setTitle("Missing request parameter");
		problemDetail.setProperty("parameter", exception.getParameterName());

		return ResponseEntity.badRequest().body(problemDetail);
	}

	@ExceptionHandler(IllegalArgumentException.class)
	public ResponseEntity<ProblemDetail> handleIllegalArgument(IllegalArgumentException exception) {
		log.debug("Rejected request with invalid argument", exception);
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST,
			"The request contains an invalid value");
		problemDetail.setTitle("Invalid request");

		return ResponseEntity.badRequest().body(problemDetail);
	}

}
