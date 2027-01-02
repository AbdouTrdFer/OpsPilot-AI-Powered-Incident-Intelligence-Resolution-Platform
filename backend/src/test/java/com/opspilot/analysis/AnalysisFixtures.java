package com.opspilot.analysis;

import java.time.Instant;
import java.util.UUID;

import com.opspilot.access.CurrentActor;
import com.opspilot.incident.InMemoryEvidenceRepository;
import com.opspilot.incident.InMemoryIncidentEventRepository;
import com.opspilot.incident.InMemoryIncidentRepository;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.runbook.InMemoryRunbookRepository;
import com.opspilot.runbook.RunbookApplicationService;
import com.opspilot.servicecatalog.InMemoryMonitoredServiceRepository;
import com.opspilot.servicecatalog.MonitoredService;

/** Wires the in-memory modules needed by analysis unit tests without a Spring context. */
final class AnalysisFixtures {

	final InMemoryMonitoredServiceRepository services = new InMemoryMonitoredServiceRepository();
	final InMemoryIncidentRepository incidentRepository = new InMemoryIncidentRepository();
	final IncidentApplicationService incidents = new IncidentApplicationService(
		incidentRepository, new InMemoryIncidentEventRepository(), services, new InMemoryEvidenceRepository(), new CurrentActor());
	final RunbookApplicationService runbooks = new RunbookApplicationService(new InMemoryRunbookRepository(), services);
	final SimilarIncidentService similarIncidents = new SimilarIncidentService(incidents, incidentRepository);
	final RunbookRecommendationService runbookRecommendations = new RunbookRecommendationService(incidents, runbooks);
	final AnalysisContextAssembler assembler = new AnalysisContextAssembler(
		incidents, services, similarIncidents, runbookRecommendations);

	UUID service(String name) {
		return services.save(new MonitoredService(UUID.randomUUID(), name, null, Instant.now())).id();
	}

}
