package com.opspilot.runbook;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import com.opspilot.persistence.ConcurrentUpdateException;

/** Fast stand-in for the JDBC repository in unit tests that need no database. */
public class InMemoryRunbookRepository implements RunbookRepository {

	private final ConcurrentMap<UUID, Runbook> runbooks = new ConcurrentHashMap<>();

	@Override
	public Runbook save(Runbook runbook) {
		Runbook stored = runbook.withVersion(runbook.version() + 1);
		runbooks.compute(runbook.id(), (id, current) -> {
			long currentVersion = current == null ? Runbook.NOT_STORED : current.version();
			if (currentVersion != runbook.version()) {
				throw new ConcurrentUpdateException("runbook", id);
			}
			return stored;
		});
		return stored;
	}

	@Override
	public Optional<Runbook> findById(UUID id) {
		return Optional.ofNullable(runbooks.get(id));
	}

	@Override
	public List<Runbook> findAll() {
		return runbooks.values().stream()
			.sorted(Comparator.comparing(Runbook::title, String.CASE_INSENSITIVE_ORDER))
			.toList();
	}

}
