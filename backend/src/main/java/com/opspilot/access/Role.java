package com.opspilot.access;

/** What a signed-in user may do. Each role includes everything the roles below it may do. */
public enum Role {

	/** Registers services and manages users. */
	ADMIN,

	/** Works on incidents, evidence, analyses and runbooks. */
	RESPONDER,

	/** Reads everything, changes nothing. */
	VIEWER

}
