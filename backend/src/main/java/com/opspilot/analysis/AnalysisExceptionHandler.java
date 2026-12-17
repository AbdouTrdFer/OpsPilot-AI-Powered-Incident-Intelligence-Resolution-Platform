package com.opspilot.analysis;

import com.opspilot.incident.IncidentNotFoundException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import java.util.stream.Collectors;

import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice(basePackageClasses = RetrievalController.class)
public class AnalysisExceptionHandler {

	@ExceptionHandler(IncidentNotFoundException.class)
	public ResponseEntity<ProblemDetail> handleIncidentNotFound(IncidentNotFoundException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.NOT_FOUND,
			"No incident exists with id " + exception.getIncidentId());
		problemDetail.setTitle("Incident not found");
		problemDetail.setProperty("incidentId", exception.getIncidentId());
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problemDetail);
	}

	@ExceptionHandler(AnalysisNotFoundException.class)
	public ResponseEntity<ProblemDetail> handleAnalysisNotFound(AnalysisNotFoundException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.NOT_FOUND,
			"No analysis exists with id " + exception.getAnalysisId());
		problemDetail.setTitle("Analysis not found");
		problemDetail.setProperty("analysisId", exception.getAnalysisId());
		return ResponseEntity.status(HttpStatus.NOT_FOUND).body(problemDetail);
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	public ResponseEntity<ProblemDetail> handleInvalidBody(MethodArgumentNotValidException exception) {
		String detail = exception.getBindingResult().getFieldErrors().stream()
			.map(error -> error.getField() + ": " + error.getDefaultMessage())
			.collect(Collectors.joining("; "));
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
		problemDetail.setTitle("Invalid analysis request");
		return ResponseEntity.badRequest().body(problemDetail);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	public ResponseEntity<ProblemDetail> handleUnreadable(HttpMessageNotReadableException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(
			HttpStatus.BAD_REQUEST,
			"Request body is malformed or contains an unsupported value");
		problemDetail.setTitle("Invalid analysis request");
		return ResponseEntity.badRequest().body(problemDetail);
	}

	@ExceptionHandler(InvalidAnalysisRequestException.class)
	public ResponseEntity<ProblemDetail> handleInvalidRequest(InvalidAnalysisRequestException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
		problemDetail.setTitle("Invalid analysis request");
		return ResponseEntity.badRequest().body(problemDetail);
	}

}
