package com.opspilot.runbook;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.stereotype.Repository;

@Repository
public class InMemoryRunbookRepository implements RunbookRepository {

	private final ConcurrentMap<UUID, Runbook> runbooks = new ConcurrentHashMap<>();

	@Override
	public Runbook save(Runbook runbook) {
		runbooks.put(runbook.id(), runbook);
		return runbook;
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
