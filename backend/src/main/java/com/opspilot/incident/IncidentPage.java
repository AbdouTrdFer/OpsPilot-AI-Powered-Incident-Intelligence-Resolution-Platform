package com.opspilot.incident;

import java.util.List;

/** One page of incidents and the number of incidents matching the filter across all pages. */
public record IncidentPage(List<Incident> content, long totalElements) {

	public IncidentPage {
		content = List.copyOf(content);
	}

}
