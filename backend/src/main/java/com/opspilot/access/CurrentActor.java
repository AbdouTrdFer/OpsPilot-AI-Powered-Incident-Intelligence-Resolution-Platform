package com.opspilot.access;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/** Names who is responsible for the current change, for audit records. */
@Component
public class CurrentActor {

	/** Used outside a request, for example at startup. */
	public static final String SYSTEM = "system";

	public String name() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication == null || !authentication.isAuthenticated() ? SYSTEM : authentication.getName();
	}

}
