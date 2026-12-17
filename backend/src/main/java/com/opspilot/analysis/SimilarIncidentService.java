package com.opspilot.analysis;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import com.opspilot.analysis.retrieval.TfIdfRanker;
import com.opspilot.incident.Evidence;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.incident.IncidentRepository;
import com.opspilot.incident.IncidentStatus;

import org.springframework.stereotype.Service;

/**
 * Finds resolved incidents whose description and resolution resemble the incident under
 * investigation, so engineers can reuse what fixed similar failures before.
 */
@Service
public class SimilarIncidentService {

	static final double MINIMUM_SCORE = 0.15;
	public static final int MAX_LIMIT = 20;

	private final IncidentApplicationService incidents;
	private final IncidentRepository incidentRepository;

	public SimilarIncidentService(IncidentApplicationService incidents, IncidentRepository incidentRepository) {
		this.incidents = incidents;
		this.incidentRepository = incidentRepository;
	}

	public List<SimilarIncident> findSimilar(UUID incidentId, int limit) {
		Incident target = incidents.get(incidentId);
		String query = queryText(target, incidents.listEvidence(incidentId));
		List<Incident> candidates = incidentRepository.findAll().stream()
			.filter(candidate -> candidate.status() == IncidentStatus.RESOLVED)
			.filter(candidate -> !candidate.id().equals(target.id()))
			.toList();

		return TfIdfRanker.rank(query, candidates, SimilarIncidentService::documentText,
				Math.min(Math.max(limit, 0), MAX_LIMIT), MINIMUM_SCORE)
			.stream()
			.map(match -> new SimilarIncident(
				match.item(),
				match.score(),
				match.item().serviceId().equals(target.serviceId())))
			.toList();
	}

	static String queryText(Incident incident, List<Evidence> evidence) {
		String evidenceText = evidence.stream().map(Evidence::content).collect(Collectors.joining(" "));
		return String.join(" ", incident.title(), nullToEmpty(incident.description()), evidenceText);
	}

	static String documentText(Incident incident) {
		return String.join(" ",
			incident.title(),
			nullToEmpty(incident.description()),
			nullToEmpty(incident.resolutionSummary()));
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value;
	}

}
