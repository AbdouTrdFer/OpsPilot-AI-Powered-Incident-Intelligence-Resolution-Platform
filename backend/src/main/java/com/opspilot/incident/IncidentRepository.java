package com.opspilot.incident;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.opspilot.persistence.ConcurrentUpdateException;

public interface IncidentRepository {

	/**
	 * Stores a new incident, or an updated one if its stored version is still the version that was read.
	 *
	 * @return the stored incident with its new version
	 * @throws ConcurrentUpdateException if someone else updated the incident in the meantime
	 */
	Incident save(Incident incident);

	Optional<Incident> findById(UUID id);

	/** Returns one page of matching incidents, newest first. */
	IncidentPage findPage(IncidentFilter filter, long offset, int limit);

	/** Returns every incident in the given status, newest first. */
	List<Incident> findByStatus(IncidentStatus status);

}
