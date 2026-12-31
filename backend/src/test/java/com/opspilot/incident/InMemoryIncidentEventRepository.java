package com.opspilot.incident;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/** Fast stand-in for the JDBC repository in unit tests that need no database. */
public class InMemoryIncidentEventRepository implements IncidentEventRepository {

	private final List<IncidentEvent> events = new CopyOnWriteArrayList<>();

	@Override
	public IncidentEvent save(IncidentEvent event) {
		events.add(event);
		return event;
	}

	@Override
	public List<IncidentEvent> findByIncidentId(UUID incidentId) {
		return events.stream()
			.filter(event -> event.incidentId().equals(incidentId))
			.sorted(Comparator.comparing(IncidentEvent::occurredAt))
			.toList();
	}
}
