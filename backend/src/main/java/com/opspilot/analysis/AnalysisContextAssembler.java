package com.opspilot.analysis;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import com.opspilot.incident.Evidence;
import com.opspilot.incident.Incident;
import com.opspilot.incident.IncidentApplicationService;
import com.opspilot.incident.IncidentEvent;
import com.opspilot.incident.IncidentEventType;
import com.opspilot.servicecatalog.MonitoredService;
import com.opspilot.servicecatalog.MonitoredServiceRepository;

import org.springframework.stereotype.Component;

/**
 * Builds a bounded, labelled {@link AnalysisContext} for an incident.
 *
 * <p>Limits keep prompts predictable in size and cost: the most recent evidence and notes are
 * kept, each text is truncated, and only the best retrieval matches are included.
 */
@Component
public class AnalysisContextAssembler {

	static final int MAX_EVIDENCE = 20;
	static final int MAX_NOTES = 10;
	static final int MAX_SIMILAR_INCIDENTS = 3;
	static final int MAX_RUNBOOKS = 3;
	static final int MAX_ITEM_LENGTH = 1_000;

	private final IncidentApplicationService incidents;
	private final MonitoredServiceRepository services;
	private final SimilarIncidentService similarIncidents;
	private final RunbookRecommendationService runbookRecommendations;

	public AnalysisContextAssembler(
			IncidentApplicationService incidents,
			MonitoredServiceRepository services,
			SimilarIncidentService similarIncidents,
			RunbookRecommendationService runbookRecommendations) {
		this.incidents = incidents;
		this.services = services;
		this.similarIncidents = similarIncidents;
		this.runbookRecommendations = runbookRecommendations;
	}

	public AnalysisContext assemble(UUID incidentId) {
		Incident incident = incidents.get(incidentId);
		String serviceName = services.findById(incident.serviceId())
			.map(MonitoredService::name)
			.orElse("unknown service");
		List<ContextSource> sources = new ArrayList<>();

		List<Evidence> evidence = mostRecent(incidents.listEvidence(incidentId), MAX_EVIDENCE,
			Comparator.comparing(Evidence::observedAt));
		for (int i = 0; i < evidence.size(); i++) {
			Evidence item = evidence.get(i);
			String title = item.type() + (item.source() == null ? "" : " from " + item.source());
			sources.add(new ContextSource(SourceKind.EVIDENCE.label(i + 1), SourceKind.EVIDENCE, item.id(),
				title, truncate(item.content()), item.observedAt(), null));
		}

		List<IncidentEvent> notes = mostRecent(incidents.listEvents(incidentId).stream()
			.filter(event -> event.type() == IncidentEventType.NOTE_ADDED)
			.toList(), MAX_NOTES, Comparator.comparing(IncidentEvent::occurredAt));
		for (int i = 0; i < notes.size(); i++) {
			IncidentEvent note = notes.get(i);
			sources.add(new ContextSource(SourceKind.NOTE.label(i + 1), SourceKind.NOTE, note.id(),
				"Investigation note", truncate(note.summary()), note.occurredAt(), null));
		}

		List<SimilarIncident> similar = similarIncidents.findSimilar(incidentId, MAX_SIMILAR_INCIDENTS);
		for (int i = 0; i < similar.size(); i++) {
			Incident match = similar.get(i).incident();
			String content = "Description: " + nullToEmpty(match.description())
				+ "\nResolution: " + nullToEmpty(match.resolutionSummary());
			sources.add(new ContextSource(SourceKind.SIMILAR_INCIDENT.label(i + 1), SourceKind.SIMILAR_INCIDENT,
				match.id(), truncate(match.title()), truncate(content), match.resolvedAt(), similar.get(i).score()));
		}

		List<RunbookRecommendation> runbooks = runbookRecommendations.recommend(incidentId, MAX_RUNBOOKS);
		for (int i = 0; i < runbooks.size(); i++) {
			RunbookRecommendation recommendation = runbooks.get(i);
			String content = "Symptoms: " + nullToEmpty(recommendation.runbook().symptoms())
				+ "\nSteps: " + recommendation.runbook().steps();
			sources.add(new ContextSource(SourceKind.RUNBOOK.label(i + 1), SourceKind.RUNBOOK,
				recommendation.runbook().id(), truncate(recommendation.runbook().title()), truncate(content),
				recommendation.runbook().updatedAt(), recommendation.score()));
		}

		return new AnalysisContext(incident, serviceName, sources, Instant.now());
	}

	static String truncate(String text) {
		if (text == null) {
			return "";
		}
		return text.length() <= MAX_ITEM_LENGTH ? text : text.substring(0, MAX_ITEM_LENGTH - 1) + "…";
	}

	private static <T> List<T> mostRecent(List<T> items, int max, Comparator<T> chronological) {
		List<T> sorted = items.stream().sorted(chronological).toList();
		return sorted.size() <= max ? sorted : sorted.subList(sorted.size() - max, sorted.size());
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value;
	}

}
