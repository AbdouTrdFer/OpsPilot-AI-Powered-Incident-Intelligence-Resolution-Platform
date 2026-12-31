package com.opspilot.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI metadata for the generated API description served at {@code /v3/api-docs} and rendered
 * by Swagger UI at {@code /swagger-ui.html}.
 */
@Configuration(proxyBeanMethods = false)
public class OpenApiConfiguration {

	public static final String WEBHOOK_TOKEN = "webhookToken";

	private static final String SESSION = "session";

	@Bean
	OpenAPI opsPilotOpenApi(@Value("${opspilot.version:0.1.0-SNAPSHOT}") String version) {
		return new OpenAPI().info(new Info()
			.title("OpsPilot API")
			.version(version)
			.description("""
				Incident intelligence and resolution API. AI-generated analyses are decision \
				support: every hypothesis is labelled as such, cites the evidence it used, and \
				requires human validation.""")
			.license(new License().name("Proprietary - portfolio project")))
			.components(new Components()
				.addSecuritySchemes(SESSION, bearer("The token returned by POST /api/v1/auth/login"))
				.addSecuritySchemes(WEBHOOK_TOKEN, bearer("The value of OPSPILOT_WEBHOOK_TOKEN")))
			.addSecurityItem(new SecurityRequirement().addList(SESSION));
	}

	private static SecurityScheme bearer(String description) {
		return new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").description(description);
	}

}
