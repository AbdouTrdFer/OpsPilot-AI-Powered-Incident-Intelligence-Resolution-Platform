package com.opspilot.incident;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.springframework.stereotype.Repository;

@Repository
public class InMemoryEvidenceRepository implements EvidenceRepository {

	private final List<Evidence> evidence = new CopyOnWriteArrayList<>();

	@Override
	public Evidence save(Evidence item) {
		evidence.add(item);
		return item;
	}

	@Override
	public List<Evidence> findByIncidentId(UUID incidentId) {
		return evidence.stream()
			.filter(item -> item.incidentId().equals(incidentId))
			.sorted(Comparator.comparing(Evidence::observedAt).thenComparing(Evidence::recordedAt))
			.toList();
	}

}
