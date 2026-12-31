package com.opspilot.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.opspilot.access.CurrentActor;
import com.opspilot.incident.EvidenceType;
import com.opspilot.incident.InMemoryEvidenceRepository;
import com.opspilot.incident.InMemoryIncidentEventRepository;
import com.opspilot.incident.InMemoryIncidentRepository;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.incident.IncidentStatus;
import com.opspilot.servicecatalog.InMemoryMonitoredServiceRepository;
import com.opspilot.servicecatalog.MonitoredService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SimilarIncidentServiceTests {

	private InMemoryIncidentRepository incidentRepository;
	private IncidentApplicationService incidents;
	private SimilarIncidentService service;
	private UUID paymentsId;
	private UUID searchId;

	@BeforeEach
	void setUp() {
		InMemoryMonitoredServiceRepository services = new InMemoryMonitoredServiceRepository();
		paymentsId = services.save(new MonitoredService(UUID.randomUUID(), "Payments", null, Instant.now())).id();
		searchId = services.save(new MonitoredService(UUID.randomUUID(), "Search", null, Instant.now())).id();
		incidentRepository = new InMemoryIncidentRepository();
		incidents = new IncidentApplicationService(
			incidentRepository, new InMemoryIncidentEventRepository(), services, new InMemoryEvidenceRepository(), new CurrentActor());
		service = new SimilarIncidentService(incidents, incidentRepository);
	}

	@Test
	void returnsResolvedIncidentsRankedBySimilarity() {
		Incident poolPast = resolved(paymentsId, "Database connection pool exhausted",
			"Requests timing out waiting for connections", "Raised pool size and fixed connection leak");
		Incident diskPast = resolved(searchId, "Disk full on search nodes",
			"Index writes failing", "Expanded volume");
		Incident current = incidents.create(searchId, "Checkout requests timing out",
			"Connection pool exhausted on primary database", IncidentSeverity.HIGH);

		List<SimilarIncident> similar = service.findSimilar(current.id(), 5);

		assertThat(similar).extracting(match -> match.incident().id()).containsExactly(poolPast.id());
		assertThat(similar.get(0).sameService()).isFalse();
		assertThat(similar).noneMatch(match -> match.incident().id().equals(diskPast.id()));
	}

	@Test
	void ignoresUnresolvedIncidentsAndTheIncidentItself() {
		incidents.create(paymentsId, "Connection pool exhausted", "Same words but still open", IncidentSeverity.LOW);
		Incident current = incidents.create(paymentsId, "Connection pool exhausted", "Timeouts", IncidentSeverity.HIGH);

		assertThat(service.findSimilar(current.id(), 5)).isEmpty();
	}

	@Test
	void usesEvidenceToImproveMatching() {
		Incident certificatePast = resolved(paymentsId, "Public API unreachable",
			"Clients fail TLS handshake", "Renewed expired TLS certificate and added expiry alert");
		Incident current = incidents.create(paymentsId, "Public API unreachable", null, IncidentSeverity.CRITICAL);
		incidents.addEvidence(current.id(), EvidenceType.LOG, "ingress",
			"x509: certificate has expired, TLS handshake error", null);

		List<SimilarIncident> similar = service.findSimilar(current.id(), 5);

		assertThat(similar).hasSize(1);
		assertThat(similar.get(0).incident().id()).isEqualTo(certificatePast.id());
		assertThat(similar.get(0).sameService()).isTrue();
	}

	@Test
	void respectsLimit() {
		for (int i = 0; i < 3; i++) {
			resolved(paymentsId, "Payment gateway timeout " + i, "Provider 504", "Failed over to backup provider");
		}
		Incident current = incidents.create(paymentsId, "Payment gateway timeout", "Provider 504", IncidentSeverity.HIGH);

		assertThat(service.findSimilar(current.id(), 2)).hasSize(2);
		assertThat(service.findSimilar(current.id(), 0)).isEmpty();
	}

	private Incident resolved(UUID serviceId, String title, String description, String resolution) {
		Incident incident = incidents.create(serviceId, title, description, IncidentSeverity.HIGH);
		incidents.transitionStatus(incident.id(), IncidentStatus.INVESTIGATING, null);
		return incidents.transitionStatus(incident.id(), IncidentStatus.RESOLVED, resolution);
	}

}
