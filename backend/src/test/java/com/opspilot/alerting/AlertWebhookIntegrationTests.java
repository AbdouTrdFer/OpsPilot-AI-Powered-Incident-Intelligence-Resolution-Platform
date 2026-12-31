package com.opspilot.alerting;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.opspilot.support.ApiTestClient;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class AlertWebhookIntegrationTests {

	private static final String PATH = "/api/v1/webhooks/alertmanager";
	private static final Instant START = Instant.now().minus(10, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.MILLIS);

	@LocalServerPort
	private int port;

	@Autowired
	private ObjectMapper objectMapper;

	private ApiTestClient api;
	private ApiTestClient sender;
	private String service;
	private UUID serviceId;
	private String group;

	@BeforeEach
	void setUp() {
		api = new ApiTestClient(port, objectMapper);
		sender = api.withToken(ApiTestClient.WEBHOOK_TOKEN);
		serviceId = api.registerService("Alerted");
		service = api.json(api.get("/api/v1/services/" + serviceId)).get("name").asString();
		group = "{}:{alertname=\"HighErrorRate\"}" + UUID.randomUUID();
	}

	@Test
	void aFiringAlertOpensAnIncidentWithTheAlertAsEvidence() {
		JsonNode result = deliver(alert("a1", "firing", START, "critical")).get(0);

		assertThat(result.get("outcome").asString()).isEqualTo("INCIDENT_CREATED");
		JsonNode incident = api.json(api.get("/api/v1/incidents/" + result.get("incidentId").asString()));
		assertThat(incident.get("serviceId").asString()).isEqualTo(serviceId.toString());
		assertThat(incident.get("title").asString()).isEqualTo("HighErrorRate: 18% of requests fail");
		assertThat(incident.get("description").asString()).isEqualTo("Error rate above 2% for a1");
		assertThat(incident.get("severity").asString()).isEqualTo("CRITICAL");
		assertThat(incident.get("status").asString()).isEqualTo("OPEN");

		JsonNode evidence = evidence(result);
		assertThat(evidence).hasSize(1);
		assertThat(evidence.get(0).get("type").asString()).isEqualTo("ALERT");
		assertThat(evidence.get(0).get("source").asString()).isEqualTo("alertmanager");
		assertThat(Instant.parse(evidence.get(0).get("observedAt").asString())).isEqualTo(START);
		assertThat(evidence.get(0).get("content").asString())
			.contains("FIRING HighErrorRate", "18% of requests fail", "instance=a1", "Rule: http://prometheus/graph");

		JsonNode events = api.json(api.get("/api/v1/incidents/" + result.get("incidentId").asString() + "/events"));
		assertThat(events.valueStream().map(event -> event.get("actor").asString())).containsOnly("alert-webhook");
	}

	@Test
	void repeatedNotificationsChangeNothing() {
		JsonNode first = deliver(alert("a1", "firing", START, "high")).get(0);

		JsonNode repeated = deliver(alert("a1", "firing", START, "high")).get(0);

		assertThat(repeated.get("outcome").asString()).isEqualTo("DUPLICATE");
		assertThat(repeated.get("incidentId")).isEqualTo(first.get("incidentId"));
		assertThat(evidence(first)).hasSize(1);
		assertThat(incidentCount()).isEqualTo(1);
	}

	@Test
	void alertsOfOneGroupShareAnIncident() {
		JsonNode first = deliver(alert("a1", "firing", START, "warning"), alert("a2", "firing", START, "critical"));

		assertThat(outcomes(first)).containsExactly("INCIDENT_CREATED", "INCIDENT_CREATED");
		JsonNode incident = api.json(api.get("/api/v1/incidents/" + first.get(0).get("incidentId").asString()));
		assertThat(incident.get("severity").asString()).as("most severe alert").isEqualTo("CRITICAL");
		assertThat(incident.get("title").asString()).endsWith("(+1 more alert)");

		// Alertmanager repeats the whole group when an alert joins it.
		JsonNode second = deliver(alert("a1", "firing", START, "warning"), alert("a2", "firing", START, "critical"),
			alert("a3", "firing", START.plusSeconds(60), "warning"));

		assertThat(outcomes(second)).containsExactly("DUPLICATE", "DUPLICATE", "EVIDENCE_ADDED");
		assertThat(evidence(first.get(0))).hasSize(3);
		assertThat(incidentCount()).isEqualTo(1);
	}

	@Test
	void aResolvedAlertAddsEvidenceButLeavesTheIncidentToPeople() {
		JsonNode firing = deliver(alert("a1", "firing", START, "high")).get(0);

		JsonNode resolved = deliver(alert("a1", "resolved", START, "high")).get(0);

		assertThat(resolved.get("outcome").asString()).isEqualTo("EVIDENCE_ADDED");
		assertThat(evidence(firing).get(1).get("content").asString()).startsWith("RESOLVED HighErrorRate at ");
		assertThat(api.json(api.get("/api/v1/incidents/" + firing.get("incidentId").asString())).get("status").asString())
			.isEqualTo("OPEN");
		assertThat(outcomes(deliver(alert("a1", "resolved", START, "high")))).containsExactly("DUPLICATE");
	}

	@Test
	void aNewOccurrenceOpensANewIncidentOnlyAfterTheOldOneWasResolved() {
		String first = deliver(alert("a1", "firing", START, "high")).get(0).get("incidentId").asString();
		JsonNode again = deliver(alert("a1", "firing", START.plusSeconds(60), "high")).get(0);
		assertThat(again.get("outcome").asString()).isEqualTo("EVIDENCE_ADDED");
		assertThat(again.get("incidentId").asString()).isEqualTo(first);

		api.resolveIncident(UUID.fromString(first), "Rolled back");
		assertThat(outcomes(deliver(alert("a1", "firing", START.plusSeconds(60), "high"))))
			.as("still firing, already handled").containsExactly("DUPLICATE");

		JsonNode next = deliver(alert("a1", "firing", START.plusSeconds(120), "high")).get(0);
		assertThat(next.get("outcome").asString()).isEqualTo("INCIDENT_CREATED");
		assertThat(next.get("incidentId").asString()).isNotEqualTo(first);

		JsonNode lateResolution = deliver(alert("a1", "resolved", START, "high")).get(0);
		assertThat(lateResolution.get("incidentId").asString()).as("belongs to the first occurrence").isEqualTo(first);
	}

	@Test
	void reportsAlertsItCannotUseWithoutFailingTheOthers() {
		String unknown = alert("a1", "firing", START, "high").replace(service, "nobody-registered-this");
		String unlabelled = alert("a2", "firing", START, "high").replace("\"service\"", "\"other\"");

		JsonNode results = deliver(unknown, unlabelled, alert("a3", "resolved", START, "high"),
			alert("a4", "firing", START, "high"));

		assertThat(outcomes(results)).containsExactly("UNKNOWN_SERVICE", "UNKNOWN_SERVICE", "IGNORED", "INCIDENT_CREATED");
		assertThat(incidentCount()).isEqualTo(1);
	}

	@Test
	void matchesServicesIgnoringCaseAndSeparatesThemWithinAGroup() {
		UUID other = api.registerService("Other");
		String otherName = api.json(api.get("/api/v1/services/" + other)).get("name").asString();

		JsonNode results = deliver(alert("a1", "firing", START, "high").replace(service, service.toUpperCase()),
			alert("a2", "firing", START, "high").replace(service, otherName));

		assertThat(outcomes(results)).containsExactly("INCIDENT_CREATED", "INCIDENT_CREATED");
		assertThat(results.get(0).get("incidentId")).isNotEqualTo(results.get(1).get("incidentId"));
	}

	@Test
	void simultaneousIdenticalDeliveriesCreateOneIncident() throws Exception {
		String body = notification(alert("a1", "firing", START, "critical"), alert("a2", "firing", START, "critical"));

		List<JsonNode> responses = simultaneously(IntStream.range(0, 8).<Callable<JsonNode>>mapToObj(i -> () -> send(body)).toList());

		assertThat(responses.stream().flatMap(response -> outcomes(response).stream())
			.collect(Collectors.groupingBy(outcome -> outcome, Collectors.counting())))
			.containsOnly(Map.entry("INCIDENT_CREATED", 2L), Map.entry("DUPLICATE", 14L));
		assertThat(incidentCount()).isEqualTo(1);
		assertThat(evidence(responses.get(0).get(0))).hasSize(2);
	}

	@Test
	void simultaneousDifferentAlertsOfAGroupShareOneIncident() throws Exception {
		List<JsonNode> responses = simultaneously(IntStream.range(0, 8).<Callable<JsonNode>>mapToObj(i ->
			() -> send(notification(alert("alert-" + i, "firing", START, "critical")))).toList());

		assertThat(incidentCount()).isEqualTo(1);
		assertThat(evidence(responses.get(0).get(0))).hasSize(8);
	}

	@Test
	void acceptsOnlyItsOwnToken() {
		String body = notification(alert("a1", "firing", START, "high"));

		assertThat(api.anonymous().post(PATH, body).statusCode()).isEqualTo(401);
		assertThat(api.withToken("wrong").post(PATH, body).statusCode()).isEqualTo(401);
		assertThat(api.post(PATH, body).statusCode()).as("administrator session").isEqualTo(401);
		assertThat(incidentCount()).isZero();

		assertThat(sender.get("/api/v1/incidents").statusCode()).as("webhook token elsewhere").isEqualTo(401);
		assertThat(sender.get(PATH).statusCode()).isEqualTo(403);
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"not json",
		"{}",
		"{\"groupKey\":\"g\"}",
		"{\"groupKey\":\"\",\"alerts\":[]}",
		"{\"groupKey\":\"g\",\"alerts\":[null]}",
		"{\"groupKey\":\"g\",\"alerts\":[{\"status\":\"firing\",\"fingerprint\":\"f\"}]}",
		"{\"groupKey\":\"g\",\"alerts\":[{\"status\":\"firing\",\"startsAt\":\"2026-12-31T00:00:00Z\"}]}",
		"{\"groupKey\":\"g\",\"alerts\":[{\"status\":\"odd\",\"startsAt\":\"2026-12-31T00:00:00Z\",\"fingerprint\":\"f\"}]}",
	})
	void rejectsMalformedNotifications(String body) {
		HttpResponse<String> response = sender.post(PATH, body);

		assertThat(response.statusCode()).isEqualTo(400);
		assertThat(sender.json(response).get("title").asString()).isEqualTo("Invalid alert notification");
	}

	private String alert(String instance, String status, Instant startsAt, String severity) {
		return """
			{"status": "%s",
			 "labels": {"alertname": "HighErrorRate", "service": "%s", "severity": "%s", "instance": "%s"},
			 "annotations": {"summary": "18%% of requests fail", "description": "Error rate above 2%% for %s"},
			 "startsAt": "%s", "endsAt": "%s", "generatorURL": "http://prometheus/graph", "fingerprint": "%s"}
			""".formatted(status, service, severity, instance, instance, startsAt,
			"resolved".equals(status) ? startsAt.plusSeconds(300) : "0001-01-01T00:00:00Z", instance);
	}

	/** Includes properties OpsPilot does not use, as Alertmanager sends them. */
	private String notification(String... alerts) {
		return """
			{"version": "4", "groupKey": %s, "truncatedAlerts": 0, "status": "firing", "receiver": "opspilot",
			 "groupLabels": {"alertname": "HighErrorRate"}, "commonLabels": {}, "commonAnnotations": {},
			 "externalURL": "http://alertmanager:9093", "alerts": [%s]}
			""".formatted(api.toJson(group), String.join(",", alerts));
	}

	private JsonNode deliver(String... alerts) {
		return send(notification(alerts));
	}

	private JsonNode send(String body) {
		HttpResponse<String> response = sender.post(PATH, body);
		assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
		return sender.json(response).get("alerts");
	}

	private JsonNode evidence(JsonNode result) {
		return api.json(api.get("/api/v1/incidents/" + result.get("incidentId").asString() + "/evidence"));
	}

	private long incidentCount() {
		return api.json(api.get("/api/v1/incidents?serviceId=" + serviceId)).get("totalElements").asLong();
	}

	private static List<String> outcomes(JsonNode results) {
		return results.valueStream().map(result -> result.get("outcome").asString()).toList();
	}

	private static <T> List<T> simultaneously(List<Callable<T>> tasks) throws Exception {
		CountDownLatch start = new CountDownLatch(1);
		List<T> results = new ArrayList<>();
		try (ExecutorServiceCloser pool = new ExecutorServiceCloser(Executors.newFixedThreadPool(tasks.size()))) {
			List<Future<T>> futures = tasks.stream().map(task -> pool.executor().submit(() -> {
				start.await();
				return task.call();
			})).toList();
			start.countDown();
			for (Future<T> future : futures) {
				results.add(future.get());
			}
		}
		return results;
	}

	/** ExecutorService only became AutoCloseable after Java 17. */
	private record ExecutorServiceCloser(ExecutorService executor) implements AutoCloseable {

		@Override
		public void close() {
			executor.shutdownNow();
		}

	}

}
