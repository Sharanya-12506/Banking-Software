package com.banklab.calculator.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Adds an "Authorize" button to the Swagger page (/swagger-ui.html).
 * Paste the token from POST /api/auth/login once; Swagger then sends it with every call.
 */
@Configuration
public class OpenApiConfig {

    @Bean
    OpenAPI calculatorOpenApi() {
        return new OpenAPI()
                .info(new Info()
                        .title("FD Calculator API")
                        .version("1.0.0")
                        .description("Lab L6, L10, L11. Log in with POST /api/auth/login (alice123 / Alice@123), "
                                + "then click Authorize and paste the token."))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")));
    }
}
