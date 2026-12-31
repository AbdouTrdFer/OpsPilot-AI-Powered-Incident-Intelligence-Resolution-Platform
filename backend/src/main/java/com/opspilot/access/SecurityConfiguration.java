package com.opspilot.access;

import jakarta.servlet.DispatcherType;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Who may call what. Rules are evaluated top to bottom and end with "deny", and every write under
 * {@code /api} needs at least RESPONDER, so a new endpoint is protected before anyone thinks about it.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

	/** Machines use their own token, which works nowhere else, and user sessions do not work here. */
	@Bean
	@Order(1)
	@ConditionalOnWebApplication
	SecurityFilterChain webhookSecurity(HttpSecurity http, SecurityProblemHandler problems,
			@Value("${opspilot.webhook.token:}") String token) throws Exception {
		return tokenOnly(http, problems, new WebhookTokenIntrospector(token))
			.securityMatcher("/api/v1/webhooks/**")
			.authorizeHttpRequests(requests -> requests
				.requestMatchers(HttpMethod.POST, "/api/v1/webhooks/**").hasAuthority(WebhookTokenIntrospector.AUTHORITY)
				.anyRequest().denyAll())
			.build();
	}

	@Bean
	@ConditionalOnWebApplication
	SecurityFilterChain apiSecurity(HttpSecurity http, SecurityProblemHandler problems,
			SessionTokenIntrospector sessions) throws Exception {
		return tokenOnly(http, problems, sessions)
			.authorizeHttpRequests(requests -> requests
				.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
				.requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
				// Served only while OPSPILOT_API_DOCS_ENABLED is true.
				.requestMatchers("/v3/api-docs", "/v3/api-docs/**", "/swagger-ui.html", "/swagger-ui/**").permitAll()
				.requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
				.requestMatchers("/api/v1/auth/**").authenticated()
				.requestMatchers("/api/v1/users", "/api/v1/users/**").hasRole(Role.ADMIN.name())
				.requestMatchers(HttpMethod.POST, "/api/v1/services").hasRole(Role.ADMIN.name())
				.requestMatchers(HttpMethod.GET, "/api/v1/**").hasRole(Role.VIEWER.name())
				.requestMatchers("/api/v1/**").hasRole(Role.RESPONDER.name())
				.anyRequest().denyAll())
			.build();
	}

	/** What both chains share: a bearer token on every request, no server state, problem details. */
	private static HttpSecurity tokenOnly(HttpSecurity http, SecurityProblemHandler problems,
			OpaqueTokenIntrospector introspector) throws Exception {
		return http
			.cors(Customizer.withDefaults())
			// No cookies or HTTP sessions: the bearer token is never sent by a browser on its own, which
			// is what makes cross-site request forgery impossible here.
			.csrf(AbstractHttpConfigurer::disable)
			.sessionManagement(sessions -> sessions.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
			.requestCache(AbstractHttpConfigurer::disable)
			.formLogin(AbstractHttpConfigurer::disable)
			.httpBasic(AbstractHttpConfigurer::disable)
			.logout(AbstractHttpConfigurer::disable)
			.oauth2ResourceServer(server -> server
				.opaqueToken(token -> token.introspector(introspector))
				.authenticationEntryPoint(problems)
				.accessDeniedHandler(problems))
			.exceptionHandling(exceptions -> exceptions
				.authenticationEntryPoint(problems)
				.accessDeniedHandler(problems))
			// Looking up a session needs the database; report an outage as 503 like everywhere else.
			.addFilterBefore(problems.storageOutageFilter(), BearerTokenAuthenticationFilter.class);
	}

	@Bean
	static RoleHierarchy roleHierarchy() {
		return RoleHierarchyImpl.withDefaultRolePrefix()
			.role(Role.ADMIN.name()).implies(Role.RESPONDER.name())
			.role(Role.RESPONDER.name()).implies(Role.VIEWER.name())
			.build();
	}

	/** BCrypt today; the stored prefix allows moving to another algorithm without resetting passwords. */
	@Bean
	static PasswordEncoder passwordEncoder() {
		return PasswordEncoderFactories.createDelegatingPasswordEncoder();
	}

}
