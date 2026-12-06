package com.opspilot.incident;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;

import com.opspilot.servicecatalog.InMemoryMonitoredServiceRepository;
import com.opspilot.servicecatalog.MonitoredService;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class IncidentApplicationServiceTests {

	private InMemoryIncidentRepository incidentRepository;
	private InMemoryMonitoredServiceRepository monitoredServiceRepository;
	private IncidentApplicationService applicationService;

	@BeforeEach
	void setUp() {
		incidentRepository = new InMemoryIncidentRepository();
		monitoredServiceRepository = new InMemoryMonitoredServiceRepository();
		applicationService = new IncidentApplicationService(incidentRepository, monitoredServiceRepository);
	}

	@Test
	void createsOpenIncidentForExistingMonitoredService() {
		UUID serviceId = registerService();

		Incident incident = applicationService.create(
			serviceId,
			"  Payment API returning 500s  ",
			"  Elevated error rate since 14:02 UTC  ",
			IncidentSeverity.HIGH);

		assertThat(incident.id()).isNotNull();
		assertThat(incident.serviceId()).isEqualTo(serviceId);
		assertThat(incident.title()).isEqualTo("Payment API returning 500s");
		assertThat(incident.description()).isEqualTo("Elevated error rate since 14:02 UTC");
		assertThat(incident.severity()).isEqualTo(IncidentSeverity.HIGH);
		assertThat(incident.status()).isEqualTo(IncidentStatus.OPEN);
		assertThat(incident.createdAt()).isNotNull();
		assertThat(incidentRepository.findById(incident.id())).contains(incident);
	}

	@Test
	void preservesNullDescriptionWhenCreatingIncident() {
		UUID serviceId = registerService();

		Incident incident = applicationService.create(serviceId, "Payment API returning 500s", null, IncidentSeverity.CRITICAL);

		assertThat(incident.description()).isNull();
	}

	@Test
	void rejectsIncidentForUnknownMonitoredService() {
		UUID unknownServiceId = UUID.fromString("00000000-0000-0000-0000-000000000011");

		assertThatThrownBy(() -> applicationService.create(
			unknownServiceId,
			"Worker failures",
			"Background jobs are failing",
			IncidentSeverity.MEDIUM))
			.isInstanceOf(UnknownMonitoredServiceForIncidentException.class)
			.hasMessageContaining(unknownServiceId.toString());
	}

	@Test
	void normalizesBlankDescriptionToNullForOracle() {
		Incident incident = applicationService.create(registerService(), "Failure", "   ", IncidentSeverity.HIGH);
		assertThat(incident.description()).isNull();
	}

	@Test
	void retrievesExistingIncident() {
		UUID serviceId = registerService();
		Incident created = applicationService.create(serviceId, "Checkout failures", "Created by unit test", IncidentSeverity.LOW);

		Incident retrieved = applicationService.get(created.id());

		assertThat(retrieved).isEqualTo(created);
	}

	@Test
	void throwsWhenIncidentDoesNotExist() {
		UUID unknownIncidentId = UUID.fromString("00000000-0000-0000-0000-000000000099");

		assertThatThrownBy(() -> applicationService.get(unknownIncidentId))
			.isInstanceOf(IncidentNotFoundException.class)
			.hasMessageContaining(unknownIncidentId.toString());
	}

	private UUID registerService() {
		UUID serviceId = UUID.randomUUID();
		monitoredServiceRepository.save(new MonitoredService(
			serviceId,
			"Payment Service",
			"Processes customer payments",
			Instant.now()));
		return serviceId;
	}

}
