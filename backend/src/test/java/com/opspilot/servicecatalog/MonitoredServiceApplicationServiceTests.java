package com.opspilot.servicecatalog;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MonitoredServiceApplicationServiceTests {

	private InMemoryMonitoredServiceRepository repository;
	private MonitoredServiceApplicationService applicationService;

	@BeforeEach
	void setUp() {
		repository = new InMemoryMonitoredServiceRepository();
		applicationService = new MonitoredServiceApplicationService(repository);
	}

	@Test
	void registersMonitoredServiceWithNormalizedText() {
		MonitoredService monitoredService = applicationService.register(
			"  Payment Service  ",
			"  Processes customer payments  ");

		assertThat(monitoredService.id()).isNotNull();
		assertThat(monitoredService.name()).isEqualTo("Payment Service");
		assertThat(monitoredService.description()).isEqualTo("Processes customer payments");
		assertThat(monitoredService.createdAt()).isNotNull();
		assertThat(repository.findById(monitoredService.id())).contains(monitoredService);
	}

	@Test
	void preservesNullDescriptionWhenRegisteringMonitoredService() {
		MonitoredService monitoredService = applicationService.register("Payment Service", null);

		assertThat(monitoredService.description()).isNull();
	}

	@Test
	void retrievesExistingMonitoredService() {
		MonitoredService registered = applicationService.register("Inventory Service", "Tracks stock");

		MonitoredService retrieved = applicationService.get(registered.id());

		assertThat(retrieved).isEqualTo(registered);
	}

	@Test
	void normalizesBlankDescriptionToNullForOracle() {
		assertThat(applicationService.register("API", "   ").description()).isNull();
	}

	@Test
	void throwsWhenMonitoredServiceDoesNotExist() {
		UUID unknownServiceId = UUID.fromString("00000000-0000-0000-0000-000000000001");

		assertThatThrownBy(() -> applicationService.get(unknownServiceId))
			.isInstanceOf(MonitoredServiceNotFoundException.class)
			.hasMessageContaining(unknownServiceId.toString());
	}

}
