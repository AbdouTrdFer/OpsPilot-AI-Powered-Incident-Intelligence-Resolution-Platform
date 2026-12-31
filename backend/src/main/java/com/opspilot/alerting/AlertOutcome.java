package com.opspilot.alerting;

/** What happened to one alert of a notification. */
public enum AlertOutcome {

	/** The alert opened a new incident and is attached to it as evidence. */
	INCIDENT_CREATED,

	/** The alert, or its resolution, was attached to an existing incident as evidence. */
	EVIDENCE_ADDED,

	/** This state of the alert was processed before; nothing changed. */
	DUPLICATE,

	/** The alert has no {@code service} label, or no registered service has that name. */
	UNKNOWN_SERVICE,

	/** The alert was resolved, but OpsPilot never saw it firing. */
	IGNORED

}
