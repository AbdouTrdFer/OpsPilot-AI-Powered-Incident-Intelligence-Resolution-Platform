package com.opspilot.analysis;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.opspilot.incident.Incident;

/**
 * Everything a hypothesis generator is allowed to see about one incident, with citation labels.
 *
 * <p>Generators must only cite labels that exist in {@link #sources()}. Guardrails enforce this
 * after generation.
 */
public record AnalysisContext(
		Incident incident,
		String serviceName,
		List<ContextSource> sources,
		Instant assembledAt) {

	public AnalysisContext {
		Objects.requireNonNull(incident, "incident must not be null");
		Objects.requireNonNull(serviceName, "serviceName must not be null");
		Objects.requireNonNull(assembledAt, "assembledAt must not be null");
		sources = List.copyOf(sources);
		long distinctLabels = sources.stream().map(ContextSource::label).distinct().count();
		if (distinctLabels != sources.size()) {
			throw new IllegalArgumentException("context source labels must be unique");
		}
	}

	public Optional<ContextSource> source(String label) {
		return Optional.ofNullable(byLabel().get(label));
	}

	public List<ContextSource> sourcesOf(SourceKind kind) {
		return sources.stream().filter(source -> source.kind() == kind).toList();
	}

	public List<String> labels() {
		return sources.stream().map(ContextSource::label).toList();
	}

	private Map<String, ContextSource> byLabel() {
		return sources.stream().collect(Collectors.toMap(ContextSource::label, Function.identity()));
	}

}
