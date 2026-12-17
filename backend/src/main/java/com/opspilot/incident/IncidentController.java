package com.opspilot.incident;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/incidents")
public class IncidentController {

	private final IncidentApplicationService applicationService;

	public IncidentController(IncidentApplicationService applicationService) {
		this.applicationService = applicationService;
	}

	@PostMapping
	public ResponseEntity<IncidentResponse> create(@Valid @RequestBody CreateIncidentRequest request) {
		Incident incident = applicationService.create(
			request.serviceId(),
			request.title(),
			request.description(),
			request.severity());
		IncidentResponse response = IncidentResponse.from(incident);

		return ResponseEntity
			.created(URI.create("/api/v1/incidents/" + response.id()))
			.body(response);
	}

	@GetMapping("/{id}")
	public IncidentResponse get(@PathVariable UUID id) {
		return IncidentResponse.from(applicationService.get(id));
	}

	@GetMapping
	public IncidentPageResponse list(
			@RequestParam(defaultValue = "0") int page,
			@RequestParam(defaultValue = "20") int size,
			@RequestParam(required = false) UUID serviceId,
			@RequestParam(required = false) IncidentStatus status,
			@RequestParam(required = false) IncidentSeverity severity) {
		validatePageRequest(page, size);

		List<IncidentResponse> matchingIncidents = applicationService.list(serviceId, status, severity).stream()
			.map(IncidentResponse::from)
			.toList();
		long requestedOffset = (long) page * size;
		int fromIndex = (int) Math.min(requestedOffset, matchingIncidents.size());
		int toIndex = Math.min(fromIndex + size, matchingIncidents.size());
		int totalPages = matchingIncidents.isEmpty()
			? 0
			: (int) Math.ceil((double) matchingIncidents.size() / size);

		return new IncidentPageResponse(
			matchingIncidents.subList(fromIndex, toIndex),
			page,
			size,
			matchingIncidents.size(),
			totalPages);
	}

	@PatchMapping("/{id}/status")
	public IncidentResponse transitionStatus(
			@PathVariable UUID id,
			@Valid @RequestBody TransitionIncidentStatusRequest request) {
		return IncidentResponse.from(applicationService.transitionStatus(
			id,
			request.status(),
			request.resolutionSummary()));
	}

	@PostMapping("/{id}/notes")
	public ResponseEntity<IncidentEventResponse> addNote(
			@PathVariable UUID id,
			@Valid @RequestBody AddIncidentNoteRequest request) {
		IncidentEventResponse response = IncidentEventResponse.from(applicationService.addNote(id, request.note()));
		return ResponseEntity
			.created(URI.create("/api/v1/incidents/" + id + "/events"))
			.body(response);
	}

	@GetMapping("/{id}/events")
	public List<IncidentEventResponse> listEvents(@PathVariable UUID id) {
		return applicationService.listEvents(id).stream()
			.map(IncidentEventResponse::from)
			.toList();
	}

	private void validatePageRequest(int page, int size) {
		if (page < 0) {
			throw new InvalidIncidentQueryException("page must be greater than or equal to 0");
		}
		if (size < 1 || size > 100) {
			throw new InvalidIncidentQueryException("size must be between 1 and 100");
		}
	}

}
