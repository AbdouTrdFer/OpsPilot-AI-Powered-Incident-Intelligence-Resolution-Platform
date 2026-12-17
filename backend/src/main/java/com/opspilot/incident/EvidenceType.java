package com.opspilot.incident;

/**
 * Kind of operational signal attached to an incident.
 *
 * <p>The type lets analysis distinguish, for example, a deployment that preceded an outage from a
 * log excerpt captured during it.
 */
public enum EvidenceType {
	ALERT,
	LOG,
	METRIC,
	TRACE,
	DEPLOYMENT,
	CONFIG_CHANGE,
	OTHER
}
