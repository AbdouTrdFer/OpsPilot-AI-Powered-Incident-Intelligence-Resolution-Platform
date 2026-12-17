package com.opspilot.analysis;

import com.opspilot.incident.IncidentNotFoundException;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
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

	@ExceptionHandler(InvalidAnalysisRequestException.class)
	public ResponseEntity<ProblemDetail> handleInvalidRequest(InvalidAnalysisRequestException exception) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, exception.getMessage());
		problemDetail.setTitle("Invalid analysis request");
		return ResponseEntity.badRequest().body(problemDetail);
	}

}
