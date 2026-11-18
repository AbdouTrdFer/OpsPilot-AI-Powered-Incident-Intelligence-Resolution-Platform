package com.opspilot.incident;

import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = IncidentController.class)
public class IncidentExceptionHandler {

	@ExceptionHandler(IncidentNotFoundException.class)
	public ResponseEntity<ProblemDetail> handleIncidentNotFound(IncidentNotFoundException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.NOT_FOUND,
			"No incident exists with id " + exception.getIncidentId());
		problemDetail.setTitle("Incident not found");
		problemDetail.setProperty("incidentId", exception.getIncidentId());

		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problemDetail);
	}

	@ExceptionHandler(UnknownMonitoredServiceForIncidentException.class)
	public ResponseEntity<ProblemDetail> handleUnknownMonitoredService(
			UnknownMonitoredServiceForIncidentException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST,
			"serviceId must reference an existing monitored service");
		problemDetail.setTitle("Invalid incident service reference");
		problemDetail.setProperty("serviceId", exception.getServiceId());

		return ResponseEntity.badRequest().body(problemDetail);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ProblemDetail> handleInvalidRequest(MethodArgumentNotValidException exception) {
		String detail = exception.getBindingResult()
			.getFieldErrors()
			.stream()
			.map(error -> error.getField() + ": " + error.getDefaultMessage())
			.collect(Collectors.joining("; "));

		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
		problemDetail.setTitle("Invalid incident request");

		return ResponseEntity.badRequest().body(problemDetail);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ProblemDetail> handleUnreadableRequest(HttpMessageNotReadableException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST,
			"Request body is malformed or contains an unsupported value");
		problemDetail.setTitle("Invalid incident request");

		return ResponseEntity.badRequest().body(problemDetail);
	}

	@ExceptionHandler(InvalidIncidentStatusTransitionException.class)
	public ResponseEntity<ProblemDetail> handleInvalidStatusTransition(
			InvalidIncidentStatusTransitionException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.CONFLICT,
			"Incident cannot transition from " + exception.getCurrentStatus()
				+ " to " + exception.getTargetStatus());
		problemDetail.setTitle("Invalid incident status transition");
		problemDetail.setProperty("incidentId", exception.getIncidentId());
		problemDetail.setProperty("currentStatus", exception.getCurrentStatus());
		problemDetail.setProperty("targetStatus", exception.getTargetStatus());

		return ResponseEntity.status(HttpStatus.CONFLICT).body(problemDetail);
	}

	@ExceptionHandler(MissingResolutionSummaryException.class)
	public ResponseEntity<ProblemDetail> handleMissingResolutionSummary(
			MissingResolutionSummaryException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST,
			"resolutionSummary is required when resolving an incident");
		problemDetail.setTitle("Missing resolution summary");
		problemDetail.setProperty("incidentId", exception.getIncidentId());

		return ResponseEntity.badRequest().body(problemDetail);
	}

	@ExceptionHandler(InvalidIncidentQueryException.class)
	public ResponseEntity<ProblemDetail> handleInvalidIncidentQuery(InvalidIncidentQueryException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST,
			exception.getMessage());
		problemDetail.setTitle("Invalid incident query");

		return ResponseEntity.badRequest().body(problemDetail);
	}

}
