package com.opspilot.access;

import java.util.Set;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Names who is responsible for the current change, for audit records. */
@Component
public class CurrentActor {

	/** Used outside a request, for example at startup. */
	public static final String SYSTEM = "system";

	/** Alerts received through the webhook. */
	public static final String ALERT_WEBHOOK = "alert-webhook";

	/** Names that no user may have, so an audit record always means what it says. */
	static final Set<String> RESERVED = Set.of(SYSTEM, ALERT_WEBHOOK);

	public String name() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication == null || !authentication.isAuthenticated() ? SYSTEM : authentication.getName();
	}

}
