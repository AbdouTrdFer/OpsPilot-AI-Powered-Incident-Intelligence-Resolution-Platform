package com.opspilot.analysis;

import com.opspilot.runbook.Runbook;

/**
 * A runbook ranked by how well its title, symptoms, and tags match the incident.
 */
public record RunbookRecommendation(Runbook runbook, double score) {
}
