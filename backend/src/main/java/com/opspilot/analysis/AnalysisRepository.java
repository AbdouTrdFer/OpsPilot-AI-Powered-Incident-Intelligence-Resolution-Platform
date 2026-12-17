package com.opspilot.analysis;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AnalysisRepository {

	IncidentAnalysis save(IncidentAnalysis analysis);

	Optional<IncidentAnalysis> findById(UUID id);

	/** Returns the incident's analyses, newest first. */
	List<IncidentAnalysis> findByIncidentId(UUID incidentId);

	List<IncidentAnalysis> findAll();

}
