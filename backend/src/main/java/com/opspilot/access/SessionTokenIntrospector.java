package com.opspilot.access;

import java.util.List;
import java.util.Map;

import com.opspilot.access.SessionRepository.ActiveSession;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.core.OAuth2TokenIntrospectionClaimNames;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;
import org.springframework.stereotype.Component;

/** Lets Spring Security's standard bearer-token support resolve OpsPilot sessions. */
@Component
class SessionTokenIntrospector implements OpaqueTokenIntrospector {

	static final String USER = "opspilot_user";

	private final SessionService sessions;

	SessionTokenIntrospector(SessionService sessions) {
		this.sessions = sessions;
	}

	@Override
	public OAuth2AuthenticatedPrincipal introspect(String token) {
		ActiveSession session = sessions.findActive(token)
			.orElseThrow(() -> new BadOpaqueTokenException("The session has ended"));
		return new DefaultOAuth2AuthenticatedPrincipal(
			session.user().username(),
			Map.of(
				USER, session.user(),
				OAuth2TokenIntrospectionClaimNames.IAT, session.createdAt(),
				OAuth2TokenIntrospectionClaimNames.EXP, session.expiresAt()),
			List.of(new SimpleGrantedAuthority("ROLE_" + session.user().role())));
	}

}
