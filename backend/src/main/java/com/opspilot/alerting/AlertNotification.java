package com.opspilot.alerting;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * The parts OpsPilot uses of an Alertmanager webhook notification (payload version 4). Grafana's
 * webhook contact point sends the same structure. Unknown properties are ignored.
 *
 * @param groupKey identifies the alert group; stays the same for every notification about it
 */
public record AlertNotification(
		@NotBlank(message = "groupKey is required")
		String groupKey,

		@NotNull(message = "alerts is required")
		@Size(max = MAX_ALERTS, message = "at most 500 alerts are accepted at once; set max_alerts in the receiver")
		List<@NotNull(message = "an alert must not be null") @Valid Alert> alerts) {

	static final int MAX_ALERTS = 500;

	/**
	 * @param fingerprint identifies the alert by its labels
	 * @param startsAt start of this occurrence; the same alert firing again later has a new one
	 */
	public record Alert(
			@NotNull(message = "status is required")
			@Pattern(regexp = "firing|resolved", message = "status must be firing or resolved")
			String status,

			Map<String, String> labels,
			Map<String, String> annotations,

			@NotNull(message = "startsAt is required")
			Instant startsAt,

			Instant endsAt,
			String generatorURL,

			@NotBlank(message = "fingerprint is required")
			String fingerprint) {

		public Alert {
			labels = labels == null ? Map.of() : labels;
			annotations = annotations == null ? Map.of() : annotations;
		}

		boolean firing() {
			return "firing".equals(status);
		}

	}

}
