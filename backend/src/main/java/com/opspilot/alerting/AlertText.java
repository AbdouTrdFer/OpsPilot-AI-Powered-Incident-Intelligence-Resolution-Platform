package com.opspilot.alerting;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

import com.opspilot.alerting.AlertNotification.Alert;
import com.opspilot.incident.Evidence;
import com.opspilot.incident.IncidentSeverity;

/** Turns alerts into incident fields and evidence, within the limits of the incident model. */
final class AlertText {

	private static final int MAX_TITLE = 150;
	private static final int MAX_DESCRIPTION = 1000;

	private AlertText() {
	}

	/** Maps common severity labels. Unknown or missing values become MEDIUM, so nothing is hidden. */
	static IncidentSeverity severity(Alert alert) {
		return switch (first(alert.labels(), "severity").toLowerCase(Locale.ROOT)) {
			case "critical", "page", "p1" -> IncidentSeverity.CRITICAL;
			case "high", "error", "major", "p2" -> IncidentSeverity.HIGH;
			case "low", "info", "none", "p4" -> IncidentSeverity.LOW;
			default -> IncidentSeverity.MEDIUM;
		};
	}

	/** For example "HighErrorRate: 18% of requests fail (+2 more alerts)". */
	static String title(List<Alert> alerts, Alert mostSevere) {
		int others = alerts.size() - 1;
		String suffix = others == 0 ? "" : " (+" + others + (others == 1 ? " more alert)" : " more alerts)");
		String summary = first(mostSevere.annotations(), "summary", "title");
		String title = summary.isEmpty() ? name(mostSevere) : name(mostSevere) + ": " + summary;
		return truncate(title, MAX_TITLE - suffix.length()) + suffix;
	}

	static String description(Alert alert) {
		return truncate(first(alert.annotations(), "description", "message", "summary"), MAX_DESCRIPTION);
	}

	static String evidence(Alert alert) {
		StringBuilder text = new StringBuilder(alert.firing() ? "FIRING " : "RESOLVED ").append(name(alert))
			.append(alert.firing() ? " since " + alert.startsAt() : " at " + observedAt(alert));
		for (String annotation : List.of("summary", "description", "message")) {
			String value = first(alert.annotations(), annotation);
			if (!value.isEmpty()) {
				text.append('\n').append(value);
			}
		}
		if (!alert.labels().isEmpty()) {
			text.append("\nLabels: ").append(new TreeMap<>(alert.labels()).entrySet().stream()
				.map(label -> label.getKey() + "=" + label.getValue())
				.collect(Collectors.joining(", ")));
		}
		if (alert.generatorURL() != null && !alert.generatorURL().isBlank()) {
			text.append("\nRule: ").append(alert.generatorURL().trim());
		}
		return truncate(text.toString(), Evidence.MAX_CONTENT_LENGTH);
	}

	/** When it happened according to the sender, but never in the future: clocks differ. */
	static Instant observedAt(Alert alert) {
		Instant now = Instant.now();
		Instant reported = alert.firing() ? alert.startsAt() : alert.endsAt();
		return reported == null || reported.isAfter(now) ? now : reported;
	}

	private static String name(Alert alert) {
		String name = first(alert.labels(), "alertname");
		return name.isEmpty() ? "Unnamed alert" : name;
	}

	private static String first(Map<String, String> values, String... keys) {
		for (String key : keys) {
			String value = values.get(key);
			if (value != null && !value.isBlank()) {
				return value.trim();
			}
		}
		return "";
	}

	/** Shortens to at most {@code max} characters without splitting an emoji in half. */
	static String truncate(String text, int max) {
		if (text.length() <= max) {
			return text;
		}
		int end = Character.isHighSurrogate(text.charAt(max - 2)) ? max - 2 : max - 1;
		return text.substring(0, end) + "…";
	}

}
