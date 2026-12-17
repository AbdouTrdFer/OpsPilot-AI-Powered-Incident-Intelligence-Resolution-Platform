package com.opspilot.runbook;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/runbooks")
public class RunbookController {

	private final RunbookApplicationService applicationService;

	public RunbookController(RunbookApplicationService applicationService) {
		this.applicationService = applicationService;
	}

	@PostMapping
	public ResponseEntity<RunbookResponse> create(@Valid @RequestBody RunbookRequest request) {
		RunbookResponse response = RunbookResponse.from(applicationService.create(request));
		return ResponseEntity.created(URI.create("/api/v1/runbooks/" + response.id())).body(response);
	}

	@GetMapping
	public List<RunbookResponse> list(
			@RequestParam(required = false) UUID serviceId,
			@RequestParam(required = false) String tag) {
		return applicationService.list(serviceId, tag).stream().map(RunbookResponse::from).toList();
	}

	@GetMapping("/{id}")
	public RunbookResponse get(@PathVariable UUID id) {
		return RunbookResponse.from(applicationService.get(id));
	}

	@PutMapping("/{id}")
	public RunbookResponse revise(@PathVariable UUID id, @Valid @RequestBody RunbookRequest request) {
		return RunbookResponse.from(applicationService.revise(id, request));
	}

}
