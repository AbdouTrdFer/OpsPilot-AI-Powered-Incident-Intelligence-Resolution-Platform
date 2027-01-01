package com.opspilot.analysis;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AnalysisRepository {

	/** Stores a new analysis. Everything except its feedback is immutable afterwards. */
	IncidentAnalysis save(IncidentAnalysis analysis);

	/** Stores the feedback of an existing analysis, replacing an earlier verdict. */
	IncidentAnalysis saveFeedback(IncidentAnalysis analysis);

	Optional<IncidentAnalysis> findById(UUID id);

	/** Returns the incident's analyses, newest first. */
	List<IncidentAnalysis> findByIncidentId(UUID incidentId);

}
