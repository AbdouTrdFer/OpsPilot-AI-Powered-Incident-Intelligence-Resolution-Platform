package com.opspilot.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.opspilot.access.CurrentActor;
import com.opspilot.incident.InMemoryEvidenceRepository;
import com.opspilot.incident.InMemoryIncidentEventRepository;
import com.opspilot.incident.InMemoryIncidentRepository;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.runbook.InMemoryRunbookRepository;
import com.opspilot.runbook.Runbook;
import com.opspilot.runbook.RunbookApplicationService;
import com.opspilot.runbook.RunbookRequest;
import com.opspilot.servicecatalog.InMemoryMonitoredServiceRepository;
import com.opspilot.servicecatalog.MonitoredService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class RunbookRecommendationServiceTests {

	private IncidentApplicationService incidents;
	private RunbookApplicationService runbooks;
	private RunbookRecommendationService service;
	private UUID paymentsId;
	private UUID searchId;

	@BeforeEach
	void setUp() {
		InMemoryMonitoredServiceRepository services = new InMemoryMonitoredServiceRepository();
		paymentsId = services.save(new MonitoredService(UUID.randomUUID(), "Payments", null, Instant.now())).id();
		searchId = services.save(new MonitoredService(UUID.randomUUID(), "Search", null, Instant.now())).id();
		incidents = new IncidentApplicationService(new InMemoryIncidentRepository(),
			new InMemoryIncidentEventRepository(), services, new InMemoryEvidenceRepository(), new CurrentActor());
		runbooks = new RunbookApplicationService(new InMemoryRunbookRepository(), services);
		service = new RunbookRecommendationService(incidents, runbooks);
	}

	@Test
	void recommendsMatchingServiceAndGlobalRunbooksOnly() {
		Runbook global = runbook(null, "Database connection pool exhausted",
			"Requests time out waiting for a database connection", List.of("database"));
		Runbook scoped = runbook(paymentsId, "Payments database failover",
			"Primary database unreachable, connection errors", List.of("database", "failover"));
		Runbook otherService = runbook(searchId, "Search database connection storm",
			"Connection pool exhausted on search", List.of("database"));
		Incident incident = incidents.create(paymentsId, "Requests timing out",
			"Connection pool exhausted on primary database", IncidentSeverity.HIGH);

		List<RunbookRecommendation> recommendations = service.recommend(incident.id(), 5);

		assertThat(recommendations).extracting(r -> r.runbook().id())
			.contains(global.id(), scoped.id())
			.doesNotContain(otherService.id());
		assertThat(recommendations.get(0).runbook().id()).isEqualTo(global.id());
	}

	@Test
	void returnsNothingWhenNoRunbookMatches() {
		runbook(null, "TLS certificate expired", "Handshake failures", List.of("tls"));
		Incident incident = incidents.create(paymentsId, "Kafka consumer lag", "Rebalance storm", IncidentSeverity.LOW);

		assertThat(service.recommend(incident.id(), 5)).isEmpty();
	}

	private Runbook runbook(UUID serviceId, String title, String symptoms, List<String> tags) {
		return runbooks.create(new RunbookRequest(serviceId, title, symptoms, "1. Investigate", tags));
	}

}
