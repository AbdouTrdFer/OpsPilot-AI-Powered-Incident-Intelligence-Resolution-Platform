package com.opspilot.alerting;

import java.util.UUID;

/**
 * @param incidentId the incident the alert belongs to, or null if there is none
 */
public record AlertResult(String fingerprint, String status, AlertOutcome outcome, UUID incidentId) {
}
