package com.opspilot.alerting;

import java.util.List;
import java.util.stream.Collectors;

import com.opspilot.config.OpenApiConfiguration;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Receives alerts from Alertmanager or Grafana.
 *
 * <p>The answer is 200 even when an alert could not be used, with the reason in the body: sending the
 * same alert again would not help. Senders retry on 5xx, which is safe because processing is idempotent.
 */
@RestController
@RequestMapping("/api/v1/webhooks")
public class AlertWebhookController {

	private final AlertIngestionService ingestion;

	public AlertWebhookController(AlertIngestionService ingestion) {
		this.ingestion = ingestion;
	}

	@SecurityRequirement(name = OpenApiConfiguration.WEBHOOK_TOKEN)
	@PostMapping("/alertmanager")
	public AlertWebhookResponse receive(@Valid @RequestBody AlertNotification notification) {
		return new AlertWebhookResponse(ingestion.ingest(notification));
	}

	@ExceptionHandler(MethodArgumentNotValidException.class)
	ProblemDetail handleInvalidNotification(MethodArgumentNotValidException exception) {
		return invalid(exception.getBindingResult().getFieldErrors().stream()
			.map(error -> error.getField() + ": " + error.getDefaultMessage())
			.sorted()
			.limit(10)
			.collect(Collectors.joining("; ")));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ProblemDetail handleUnreadableNotification() {
		return invalid("Request body is malformed or contains an unsupported value");
	}

	private static ProblemDetail invalid(String detail) {
		ProblemDetail problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail);
		problemDetail.setTitle("Invalid alert notification");
		return problemDetail;
	}

	public record AlertWebhookResponse(List<AlertResult> alerts) {
	}

}
