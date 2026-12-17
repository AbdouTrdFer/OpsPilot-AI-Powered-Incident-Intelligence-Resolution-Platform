package com.opspilot.analysis;

import java.util.List;
import java.util.UUID;

import com.opspilot.analysis.retrieval.TfIdfRanker;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.runbook.Runbook;
import com.opspilot.runbook.RunbookApplicationService;

import org.springframework.stereotype.Service;

/**
 * Recommends runbooks that apply to the incident's service (or globally) and whose symptoms match
 * the incident description and evidence.
 */
@Service
public class RunbookRecommendationService {

	static final double MINIMUM_SCORE = 0.10;
	public static final int MAX_LIMIT = 20;

	private final IncidentApplicationService incidents;
	private final RunbookApplicationService runbooks;

	public RunbookRecommendationService(IncidentApplicationService incidents, RunbookApplicationService runbooks) {
		this.incidents = incidents;
		this.runbooks = runbooks;
	}

	public List<RunbookRecommendation> recommend(UUID incidentId, int limit) {
		Incident incident = incidents.get(incidentId);
		String query = SimilarIncidentService.queryText(incident, incidents.listEvidence(incidentId));

		return TfIdfRanker.rank(query, runbooks.applicableTo(incident.serviceId()),
				RunbookRecommendationService::documentText,
				Math.min(Math.max(limit, 0), MAX_LIMIT), MINIMUM_SCORE)
			.stream()
			.map(match -> new RunbookRecommendation(match.item(), match.score()))
			.toList();
	}

	static String documentText(Runbook runbook) {
		return String.join(" ",
			runbook.title(),
			runbook.symptoms() == null ? "" : runbook.symptoms(),
			String.join(" ", runbook.tags()));
	}

}
