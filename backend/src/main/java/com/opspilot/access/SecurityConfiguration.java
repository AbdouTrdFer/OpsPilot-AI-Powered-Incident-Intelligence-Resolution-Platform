package com.opspilot.access;

import jakarta.servlet.DispatcherType;

import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Who may call what. Rules are evaluated top to bottom and end with "deny", and every write under
 * {@code /api} needs at least RESPONDER, so a new endpoint is protected before anyone thinks about it.
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {

	@Bean
	@ConditionalOnWebApplication
	SecurityFilterChain apiSecurity(HttpSecurity http, SecurityProblemHandler problems) throws Exception {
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
			.oauth2ResourceServer(server -> server
				.opaqueToken(Customizer.withDefaults())
				.authenticationEntryPoint(problems)
				.accessDeniedHandler(problems))
			.exceptionHandling(exceptions -> exceptions
				.authenticationEntryPoint(problems)
				.accessDeniedHandler(problems))
			// Looking up a session needs the database; report an outage as 503 like everywhere else.
			.addFilterBefore(problems.storageOutageFilter(), BearerTokenAuthenticationFilter.class)
			.build();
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
