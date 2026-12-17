package com.opspilot.runbook;

import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = RunbookController.class)
public class RunbookExceptionHandler {

	@ExceptionHandler(RunbookNotFoundException.class)
	public ResponseEntity<ProblemDetail> handleNotFound(RunbookNotFoundException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.NOT_FOUND,
			"No runbook exists with id " + exception.getRunbookId());
		problemDetail.setTitle("Runbook not found");
		problemDetail.setProperty("runbookId", exception.getRunbookId());
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problemDetail);
	}

	@ExceptionHandler(UnknownMonitoredServiceForRunbookException.class)
	public ResponseEntity<ProblemDetail> handleUnknownService(UnknownMonitoredServiceForRunbookException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST,
			"serviceId must reference an existing monitored service");
		problemDetail.setTitle("Invalid runbook service reference");
		problemDetail.setProperty("serviceId", exception.getServiceId());
		return ResponseEntity.badRequest().body(problemDetail);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ProblemDetail> handleInvalidRequest(MethodArgumentNotValidException exception) {
		String detail = exception.getBindingResult().getFieldErrors().stream()
			.map(error -> error.getField() + ": " + error.getDefaultMessage())
			.collect(Collectors.joining("; "));
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
		problemDetail.setTitle("Invalid runbook request");
		return ResponseEntity.badRequest().body(problemDetail);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ProblemDetail> handleUnreadable(HttpMessageNotReadableException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST,
			"Request body is malformed or contains an unsupported value");
		problemDetail.setTitle("Invalid runbook request");
		return ResponseEntity.badRequest().body(problemDetail);
	}

}
