package com.opspilot.incident;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/incidents/{incidentId}/evidence")
public class EvidenceController {

	private final IncidentApplicationService applicationService;

	public EvidenceController(IncidentApplicationService applicationService) {
		this.applicationService = applicationService;
	}

	@PostMapping
	public ResponseEntity<EvidenceResponse> add(
			@PathVariable UUID incidentId,
			@Valid @RequestBody AddEvidenceRequest request) {
		Evidence evidence = applicationService.addEvidence(
			incidentId,
			request.type(),
			request.source(),
			request.content(),
			request.observedAt());

		return ResponseEntity
			.created(URI.create("/api/v1/incidents/" + incidentId + "/evidence/" + evidence.id()))
			.body(EvidenceResponse.from(evidence));
	}

	@GetMapping
	public List<EvidenceResponse> list(@PathVariable UUID incidentId) {
		return applicationService.listEvidence(incidentId).stream()
			.map(EvidenceResponse::from)
			.toList();
	}

}
