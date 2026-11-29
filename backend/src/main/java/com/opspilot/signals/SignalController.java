package com.opspilot.signals;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SignalController {
	private final SignalApplicationService service;
	private final byte[] configuredKey;

	public SignalController(SignalApplicationService service,
			@Value("${OPSPILOT_COLLECTOR_API_KEY:}") String configuredKey) {
		this.service = service;
		this.configuredKey = configuredKey.getBytes(StandardCharsets.UTF_8);
	}

	@PostMapping("/api/v1/signals")
	public ResponseEntity<?> accept(@RequestHeader(value = "X-API-Key", required = false) String key,
			@RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
			@Valid @RequestBody SignalRequest request) {
		if (configuredKey.length == 0) {
			return problem(HttpStatus.SERVICE_UNAVAILABLE, "Collector API key is not configured");
		}
		if (key == null || !MessageDigest.isEqual(configuredKey, key.getBytes(StandardCharsets.UTF_8))) {
			return problem(HttpStatus.UNAUTHORIZED, "Invalid collector credentials");
		}
		if (idempotencyKey == null || idempotencyKey.isBlank() || idempotencyKey.length() > 150) {
			return problem(HttpStatus.BAD_REQUEST, "Idempotency-Key must have 1 to 150 characters");
		}
		return ResponseEntity.accepted().body(service.accept(idempotencyKey, request));
	}

	@GetMapping("/api/v1/incidents/{id}/signals")
	public List<SignalEvent> events(@PathVariable UUID id) {
		return service.events(id);
	}

	private ResponseEntity<ProblemDetail> problem(HttpStatus status, String detail) {
		ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
		problem.setTitle("Signal request rejected");
		return ResponseEntity.status(status).body(problem);
	}
}
