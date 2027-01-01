package com.opspilot.runbook;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.opspilot.persistence.ConcurrentUpdateException;

public interface RunbookRepository {

	/**
	 * Stores a new runbook, or a revision if its stored version is still the version that was read.
	 *
	 * @return the stored runbook with its new version
	 * @throws ConcurrentUpdateException if someone else revised the runbook in the meantime
	 */
	Runbook save(Runbook runbook);

	Optional<Runbook> findById(UUID id);

	/** Returns every runbook ordered by title. */
	List<Runbook> findAll();

}
