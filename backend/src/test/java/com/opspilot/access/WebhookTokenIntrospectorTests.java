package com.opspilot.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException;

class WebhookTokenIntrospectorTests {

	private static final String TOKEN = "0123456789abcdef0123456789abcdef";

	@Test
	void acceptsTheConfiguredTokenOnly() {
		WebhookTokenIntrospector introspector = new WebhookTokenIntrospector(TOKEN);

		assertThat(introspector.introspect(TOKEN).getName()).isEqualTo("alert-webhook");
		assertThatThrownBy(() -> introspector.introspect(TOKEN + "x")).isInstanceOf(BadOpaqueTokenException.class);
	}

	@Test
	void acceptsNobodyWithoutAConfiguredToken() {
		assertThatThrownBy(() -> new WebhookTokenIntrospector("").introspect("")).isInstanceOf(BadOpaqueTokenException.class);
	}

	@Test
	void refusesToStartWithAGuessableToken() {
		assertThatThrownBy(() -> new WebhookTokenIntrospector("short")).isInstanceOf(IllegalStateException.class)
			.hasMessageNotContaining("'short'");
	}

}
