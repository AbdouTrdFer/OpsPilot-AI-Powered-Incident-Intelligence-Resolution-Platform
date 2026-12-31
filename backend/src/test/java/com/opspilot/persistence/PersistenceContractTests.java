package com.opspilot.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.opspilot.OpspilotBackendApplication;
import com.opspilot.analysis.AnalysisRepository;
import com.opspilot.analysis.FeedbackVerdict;
import com.opspilot.analysis.IncidentAnalysis;
import com.opspilot.analysis.IncidentAnalysisService;
import com.opspilot.incident.Evidence;
import com.opspilot.incident.EvidenceType;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.incident.IncidentEvent;
import com.opspilot.incident.IncidentEventRepository;
import com.opspilot.incident.IncidentEventType;
import com.opspilot.incident.IncidentFilter;
import com.opspilot.incident.IncidentPage;
import com.opspilot.incident.IncidentRepository;
import com.opspilot.incident.IncidentSeverity;
import com.opspilot.incident.IncidentStatus;
import com.opspilot.incident.InvalidIncidentStatusTransitionException;
import com.opspilot.runbook.Runbook;
import com.opspilot.runbook.RunbookApplicationService;
import com.opspilot.runbook.RunbookRepository;
import com.opspilot.runbook.RunbookRequest;
import com.opspilot.servicecatalog.MonitoredService;
import com.opspilot.servicecatalog.MonitoredServiceApplicationService;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.jdbc.autoconfigure.JdbcConnectionDetails;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/**
 * What every supported database must guarantee. Subclasses choose the database, so H2 results and
 * real Oracle results come from exactly the same assertions.
 */
abstract class PersistenceContractTests {

	private static final Instant NANOS = Instant.parse("2026-12-05T10:15:30.123456789Z");

	@Autowired
	private MonitoredServiceApplicationService services;
	@Autowired
	private IncidentApplicationService incidents;
	@Autowired
	private IncidentRepository incidentRepository;
	@Autowired
	private RunbookApplicationService runbooks;
	@Autowired
	private RunbookRepository runbookRepository;
	@Autowired
	private IncidentAnalysisService analyses;
	@Autowired
	private AnalysisRepository analysisRepository;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private Flyway flyway;
	@Autowired
	private JdbcConnectionDetails connection;
	@MockitoSpyBean
	private IncidentEventRepository eventRepository;

	@Test
	void migrationsAreCompleteAndRepeatable() {
		assertThat(flyway.info().pending()).isEmpty();
		flyway.validate();
		assertThat(flyway.migrate().migrationsExecuted).isZero();
	}

	@Test
	void incidentRoundTripsExactly() {
		UUID serviceId = service();
		Incident incident = new Incident(UUID.randomUUID(), serviceId, "Échec du paiement 💳", "é".repeat(1000),
			IncidentSeverity.HIGH, IncidentStatus.RESOLVED, "✓".repeat(4000), NANOS, NANOS.plusNanos(1), NANOS.plusNanos(2));

		Incident stored = incidentRepository.save(incident);

		assertThat(stored.version()).isEqualTo(1);
		assertThat(incidentRepository.findById(incident.id())).contains(stored);
		assertThat(stored.resolutionSummary()).isEqualTo(incident.resolutionSummary());
		assertThat(stored.createdAt()).isEqualTo(NANOS);
	}

	@Test
	void evidenceRoundTripsAndIsOrderedByObservation() {
		UUID incidentId = incident(service()).id();
		Evidence later = incidents.addEvidence(incidentId, EvidenceType.LOG, "loki", "日志 ".repeat(1000).trim(), NANOS);
		Evidence earlier = incidents.addEvidence(incidentId, EvidenceType.ALERT, null, "5xx rate 18%",
			NANOS.minusSeconds(60));

		assertThat(incidents.listEvidence(incidentId)).containsExactly(earlier, later);
	}

	@Test
	void timelineKeepsInsertionOrderWhenTimestampsAreEqual() {
		UUID incidentId = incident(service()).id();
		Instant sameInstant = Instant.now().plus(1, ChronoUnit.HOURS);
		List<UUID> written = new ArrayList<>();
		for (int i = 0; i < 20; i++) {
			IncidentEvent event = new IncidentEvent(UUID.randomUUID(), incidentId, IncidentEventType.NOTE_ADDED,
				IncidentStatus.OPEN, IncidentStatus.OPEN, "note " + i, "alice", sameInstant);
			written.add(eventRepository.save(event).id());
		}

		assertThat(incidents.listEvents(incidentId)).extracting(IncidentEvent::id).endsWith(written.toArray(UUID[]::new));
		assertThat(incidents.listEvents(incidentId)).last().extracting(IncidentEvent::actor).isEqualTo("alice");
	}

	@Test
	void pagesAndFiltersInTheDatabase() {
		UUID serviceId = service();
		Incident first = incident(serviceId);
		Incident second = incident(serviceId);
		Incident third = incidents.transitionStatus(incident(serviceId).id(), IncidentStatus.INVESTIGATING, null);
		incident(service());

		IncidentPage firstPage = incidents.list(new IncidentFilter(serviceId, null, null), 0, 2);
		IncidentPage secondPage = incidents.list(new IncidentFilter(serviceId, null, null), 1, 2);
		IncidentPage beyond = incidents.list(new IncidentFilter(serviceId, null, null), 9, 2);

		assertThat(firstPage.totalElements()).isEqualTo(3);
		assertThat(firstPage.content()).extracting(Incident::id).containsExactly(third.id(), second.id());
		assertThat(secondPage.content()).extracting(Incident::id).containsExactly(first.id());
		assertThat(beyond.content()).isEmpty();
		assertThat(incidents.list(new IncidentFilter(serviceId, IncidentStatus.INVESTIGATING, IncidentSeverity.HIGH), 0, 10)
			.content()).containsExactly(third);
		assertThat(incidents.list(new IncidentFilter(serviceId, IncidentStatus.RESOLVED, null), 0, 10).totalElements())
			.isZero();
	}

	@Test
	void onlyOneOfManySimultaneousTransitionsSucceeds() throws Exception {
		UUID incidentId = incident(service()).id();
		int responders = 8;
		List<Callable<Incident>> attempts = new ArrayList<>();
		for (int i = 0; i < responders; i++) {
			attempts.add(() -> incidents.transitionStatus(incidentId, IncidentStatus.INVESTIGATING, null));
		}

		List<Throwable> failures = runTogether(attempts);

		assertThat(failures).hasSize(responders - 1).allSatisfy(failure -> assertThat(failure)
			.isInstanceOfAny(ConcurrentUpdateException.class, InvalidIncidentStatusTransitionException.class));
		assertThat(incidents.get(incidentId).version()).isEqualTo(2);
		assertThat(incidents.listEvents(incidentId)).extracting(IncidentEvent::type)
			.containsExactly(IncidentEventType.CREATED, IncidentEventType.STATUS_CHANGED);
	}

	@Test
	void aStaleIncidentCannotOverwriteANewerOne() {
		Incident stale = incident(service());
		incidents.transitionStatus(stale.id(), IncidentStatus.INVESTIGATING, null);

		Incident lateChange = stale.transitionTo(IncidentStatus.INVESTIGATING, null, Instant.now());

		assertThatExceptionOfType(ConcurrentUpdateException.class).isThrownBy(() -> incidentRepository.save(lateChange));
		assertThat(incidents.get(stale.id()).version()).isEqualTo(2);
	}

	@Test
	void statusAndTimelineCommitTogetherOrNotAtAll() {
		Incident incident = incident(service());
		doThrow(new DataAccessResourceFailureException("connection lost")).when(eventRepository)
			.save(argThat(event -> event != null && event.type() == IncidentEventType.STATUS_CHANGED
				&& event.incidentId().equals(incident.id())));

		assertThatThrownBy(() -> incidents.transitionStatus(incident.id(), IncidentStatus.INVESTIGATING, null))
			.isInstanceOf(DataAccessResourceFailureException.class);

		assertThat(incidents.get(incident.id())).isEqualTo(incident);
	}

	@Test
	void runbookRoundTripsWithOrderedTagsAndLongSteps() {
		String steps = "é".repeat(Runbook.MAX_STEPS_LENGTH);
		Runbook created = runbooks.create(new RunbookRequest(null, "Pool exhaustion", "x".repeat(2000), steps,
			List.of("zeta", "alpha", "database")));

		assertThat(runbooks.get(created.id())).isEqualTo(created);
		assertThat(runbooks.list(null, "alpha")).contains(created);

		Runbook revised = runbooks.revise(created.id(), new RunbookRequest(null, "Pool exhaustion v2", " ", "1. Check",
			List.of("database", "beta")));

		assertThat(runbooks.get(created.id())).isEqualTo(revised);
		assertThat(revised.tags()).containsExactly("database", "beta");
		assertThat(revised.symptoms()).isNull();
		Runbook staleRevision = created.revise("Late edit", null, "1. Old", List.of(), Instant.now());
		assertThatExceptionOfType(ConcurrentUpdateException.class).isThrownBy(() -> runbookRepository.save(staleRevision));
		assertThat(runbooks.get(created.id())).isEqualTo(revised);
	}

	@Test
	void analysisAuditRecordAndFeedbackRoundTrip() {
		UUID incidentId = incident(service()).id();
		incidents.addEvidence(incidentId, EvidenceType.LOG, "loki", "HikariPool - Connection is not available", null);

		IncidentAnalysis analysis = analyses.analyze(incidentId);
		assertThat(analysisRepository.findById(analysis.id())).contains(analysis);

		IncidentAnalysis reviewed = analyses.recordFeedback(analysis.id(), FeedbackVerdict.ACCEPTED, "Confirmé");
		assertThat(analyses.list(incidentId)).containsExactly(reviewed);
		assertThat(incidents.listEvents(incidentId)).extracting(IncidentEvent::type)
			.endsWith(IncidentEventType.ANALYSIS_GENERATED, IncidentEventType.ANALYSIS_REVIEWED);
	}

	@Test
	void blankDescriptionsReadBackAsTheyWereReturned() {
		MonitoredService service = services.register("blank-" + UUID.randomUUID(), "  ");
		Incident incident = incidents.create(service.id(), "No description", "", IncidentSeverity.LOW);

		assertThat(services.get(service.id())).isEqualTo(service);
		assertThat(incidents.get(incident.id())).isEqualTo(incident);
		assertThat(incident.description()).isNull();
	}

	@Test
	void constraintsRejectOrphanedAndInconsistentRows() {
		assertThatThrownBy(() -> jdbc.update("""
			INSERT INTO incidents (id, service_id, title, severity, status, created_at, updated_at, version)
			VALUES (?, ?, 'orphan', 'HIGH', 'OPEN', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP, 1)
			""", UUID.randomUUID().toString(), UUID.randomUUID().toString()))
			.isInstanceOf(DataIntegrityViolationException.class);

		UUID incidentId = incident(service()).id();
		assertThatThrownBy(() -> jdbc.update("UPDATE incidents SET status = 'RESOLVED' WHERE id = ?", incidentId.toString()))
			.isInstanceOf(DataIntegrityViolationException.class);
	}

	/** A second backend instance (or the same one after a restart) sees and safely updates the same data. */
	@Test
	void backendInstancesShareTheSameState() {
		Incident incident = incident(service());
		incidents.addEvidence(incident.id(), EvidenceType.METRIC, "prometheus", "pool usage 100%", null);

		try (ConfigurableApplicationContext secondInstance = startSecondInstance()) {
			IncidentApplicationService otherIncidents = secondInstance.getBean(IncidentApplicationService.class);
			assertThat(otherIncidents.get(incident.id())).isEqualTo(incident);
			assertThat(otherIncidents.listEvidence(incident.id())).isEqualTo(incidents.listEvidence(incident.id()));
			otherIncidents.transitionStatus(incident.id(), IncidentStatus.INVESTIGATING, null);
		}

		assertThat(incidents.get(incident.id()).status()).isEqualTo(IncidentStatus.INVESTIGATING);
		assertThatExceptionOfType(ConcurrentUpdateException.class).isThrownBy(() -> incidentRepository.save(
			incident.transitionTo(IncidentStatus.INVESTIGATING, null, Instant.now())));
	}

	private ConfigurableApplicationContext startSecondInstance() {
		return new SpringApplicationBuilder(OpspilotBackendApplication.class)
			.web(WebApplicationType.NONE)
			.run(
				"--spring.datasource.url=" + connection.getJdbcUrl(),
				"--spring.datasource.username=" + connection.getUsername(),
				"--spring.datasource.password=" + connection.getPassword());
	}

	private UUID service() {
		return services.register("persistence-" + UUID.randomUUID(), "Used by persistence tests").id();
	}

	private Incident incident(UUID serviceId) {
		return incidents.create(serviceId, "Checkout errors", "Pool timeouts", IncidentSeverity.HIGH);
	}

	private static List<Throwable> runTogether(List<? extends Callable<?>> calls) throws InterruptedException {
		ExecutorService executor = Executors.newFixedThreadPool(calls.size());
		try {
			List<Throwable> failures = new ArrayList<>();
			for (Future<?> result : executor.invokeAll(new ArrayList<Callable<Object>>(calls.stream()
					.map(call -> (Callable<Object>) call::call).toList()), 60, TimeUnit.SECONDS)) {
				try {
					result.get();
				}
				catch (ExecutionException exception) {
					failures.add(exception.getCause());
				}
			}
			return failures;
		}
		finally {
			executor.shutdownNow();
		}
	}

}
