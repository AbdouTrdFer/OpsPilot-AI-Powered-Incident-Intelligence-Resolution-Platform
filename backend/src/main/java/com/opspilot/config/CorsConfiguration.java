package com.opspilot.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Allows the browser dashboard to call the API from its own origin.
 *
 * <p>Origins are an explicit allow-list from {@code OPSPILOT_CORS_ALLOWED_ORIGINS}; wildcards are
 * not used. Only the methods and headers the API needs are permitted. Credentials (cookies) are not
 * allowed because the API authenticates with a bearer token only.
 */
@Configuration(proxyBeanMethods = false)
public class CorsConfiguration implements WebMvcConfigurer {

	private final String[] allowedOrigins;

	public CorsConfiguration(@Value("${opspilot.cors.allowed-origins:http://localhost:3000}") String[] allowedOrigins) {
		this.allowedOrigins = allowedOrigins;
	}

	@Override
	public void addCorsMappings(CorsRegistry registry) {
		registry.addMapping("/api/**")
			.allowedOrigins(allowedOrigins)
			.allowedMethods("GET", "POST", "PUT", "PATCH", "OPTIONS")
			.allowedHeaders("Authorization", "Content-Type", "Accept", "X-Request-Id")
			.exposedHeaders("Location", "X-Request-Id")
			.allowCredentials(false)
			.maxAge(3600);
	}

}
