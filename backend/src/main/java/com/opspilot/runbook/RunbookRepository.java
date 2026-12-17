package com.opspilot.runbook;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface RunbookRepository {

	Runbook save(Runbook runbook);

	Optional<Runbook> findById(UUID id);

	/** Returns every runbook ordered by title. */
	List<Runbook> findAll();

}
