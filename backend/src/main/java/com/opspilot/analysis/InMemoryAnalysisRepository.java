package com.opspilot.analysis;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import org.springframework.stereotype.Repository;

@Repository
public class InMemoryAnalysisRepository implements AnalysisRepository {

	private final ConcurrentMap<UUID, IncidentAnalysis> analyses = new ConcurrentHashMap<>();

	@Override
	public IncidentAnalysis save(IncidentAnalysis analysis) {
		analyses.put(analysis.id(), analysis);
		return analysis;
	}

	@Override
	public Optional<IncidentAnalysis> findById(UUID id) {
		return Optional.ofNullable(analyses.get(id));
	}

	@Override
	public List<IncidentAnalysis> findByIncidentId(UUID incidentId) {
		return analyses.values().stream()
			.filter(analysis -> analysis.incidentId().equals(incidentId))
			.sorted(Comparator.comparing(IncidentAnalysis::createdAt).reversed())
			.toList();
	}

	@Override
	public List<IncidentAnalysis> findAll() {
		return analyses.values().stream()
			.sorted(Comparator.comparing(IncidentAnalysis::createdAt).reversed())
			.toList();
	}

}
