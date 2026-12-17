package com.opspilot.analysis;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class AnalysisController {

	private final IncidentAnalysisService analyses;

	public AnalysisController(IncidentAnalysisService analyses) {
		this.analyses = analyses;
	}

	/** Reports which generator is active so clients can label AI assistance correctly. */
	@GetMapping("/analysis/status")
	public AnalysisStatusResponse status() {
		return analyses.status();
	}

	/** Runs a new analysis. Each call creates a new auditable record; earlier analyses are kept. */
	@PostMapping("/incidents/{incidentId}/analyses")
	public ResponseEntity<AnalysisResponse> analyze(@PathVariable UUID incidentId) {
		AnalysisResponse response = AnalysisResponse.from(analyses.analyze(incidentId));
		return ResponseEntity.created(URI.create("/api/v1/analyses/" + response.id())).body(response);
	}

	@GetMapping("/incidents/{incidentId}/analyses")
	public List<AnalysisResponse> list(@PathVariable UUID incidentId) {
		return analyses.list(incidentId).stream().map(AnalysisResponse::from).toList();
	}

	/** Records whether the analysis helped. This is how analysis quality is measured over time. */
	@PutMapping("/analyses/{analysisId}/feedback")
	public AnalysisResponse feedback(
			@PathVariable UUID analysisId,
			@Valid @RequestBody AnalysisFeedbackRequest request) {
		return AnalysisResponse.from(analyses.recordFeedback(analysisId, request.verdict(), request.comment()));
	}

	@GetMapping("/analyses/{analysisId}")
	public AnalysisResponse get(@PathVariable UUID analysisId) {
		return AnalysisResponse.from(analyses.get(analysisId));
	}

}
