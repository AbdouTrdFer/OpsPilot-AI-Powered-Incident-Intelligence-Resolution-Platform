package com.opspilot.incident;

import java.util.List;
import java.util.UUID;

public interface EvidenceRepository {

	Evidence save(Evidence evidence);

	/** Returns the incident's evidence ordered by observation time, oldest first. */
	List<Evidence> findByIncidentId(UUID incidentId);

}
