package com.opspilot.analysis;

import com.opspilot.incident.Incident;

/**
 * A previously resolved incident that resembles the one under investigation.
 *
 * @param score TF-IDF cosine similarity in {@code [0, 1]}
 * @param sameService whether the match affected the same monitored service
 */
public record SimilarIncident(Incident incident, double score, boolean sameService) {
}
