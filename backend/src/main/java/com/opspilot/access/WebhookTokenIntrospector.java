package com.opspilot.access;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;

/**
 * Accepts the one static token shared with the alert sender. Without a configured token the webhook
 * accepts nobody. Not a bean, so it can never be mistaken for the introspector of user sessions.
 */
class WebhookTokenIntrospector implements OpaqueTokenIntrospector {

	static final String AUTHORITY = "ALERT_SOURCE";

	private static final int MIN_TOKEN_LENGTH = 32;
	private static final Logger log = LoggerFactory.getLogger(WebhookTokenIntrospector.class);

	private final byte[] expected;

	WebhookTokenIntrospector(String token) {
		if (token.isBlank()) {
			log.info("The alert webhook is disabled. Set OPSPILOT_WEBHOOK_TOKEN to enable it.");
			expected = null;
		}
		else if (token.length() < MIN_TOKEN_LENGTH) {
			throw new IllegalStateException("OPSPILOT_WEBHOOK_TOKEN must have at least " + MIN_TOKEN_LENGTH + " characters");
		}
		else {
			expected = token.getBytes(StandardCharsets.UTF_8);
		}
	}

	@Override
	public OAuth2AuthenticatedPrincipal introspect(String token) {
		// isEqual takes the same time wherever the first difference is, so timing reveals nothing.
		if (expected == null || !MessageDigest.isEqual(expected, token.getBytes(StandardCharsets.UTF_8))) {
			throw new BadOpaqueTokenException("Unknown webhook token");
		}
		return new DefaultOAuth2AuthenticatedPrincipal(CurrentActor.ALERT_WEBHOOK,
			Map.of("sub", CurrentActor.ALERT_WEBHOOK), List.of(new SimpleGrantedAuthority(AUTHORITY)));
	}

}
