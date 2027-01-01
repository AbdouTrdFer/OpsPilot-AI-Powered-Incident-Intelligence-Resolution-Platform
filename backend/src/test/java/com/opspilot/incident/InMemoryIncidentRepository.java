package com.opspilot.incident;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Predicate;

import com.opspilot.persistence.ConcurrentUpdateException;

/** Fast stand-in for the JDBC repository in unit tests that need no database. */
public class InMemoryIncidentRepository implements IncidentRepository {

	private final ConcurrentMap<UUID, Incident> incidents = new ConcurrentHashMap<>();

	@Override
	public Incident save(Incident incident) {
		Incident stored = incident.withVersion(incident.version() + 1);
		incidents.compute(incident.id(), (id, current) -> {
			long currentVersion = current == null ? Incident.NOT_STORED : current.version();
			if (currentVersion != incident.version()) {
				throw new ConcurrentUpdateException("incident", id);
			}
			return stored;
		});
		return stored;
	}

	@Override
	public Optional<Incident> findById(UUID id) {
		return Optional.ofNullable(incidents.get(id));
	}

	@Override
	public IncidentPage findPage(IncidentFilter filter, long offset, int limit) {
		List<Incident> matching = newestFirst(incident ->
			(filter.serviceId() == null || filter.serviceId().equals(incident.serviceId()))
				&& (filter.status() == null || filter.status() == incident.status())
				&& (filter.severity() == null || filter.severity() == incident.severity()));
		return new IncidentPage(matching.stream().skip(offset).limit(limit).toList(), matching.size());
	}

	@Override
	public List<Incident> findByStatus(IncidentStatus status) {
		return newestFirst(incident -> incident.status() == status);
	}

	private List<Incident> newestFirst(Predicate<Incident> condition) {
		return incidents.values().stream()
			.filter(condition)
			.sorted(Comparator.comparing(Incident::createdAt).reversed())
			.toList();
	}

}
