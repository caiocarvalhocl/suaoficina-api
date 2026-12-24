package com.suaoficina.config;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.info.Contact;
import io.swagger.v3.oas.annotations.info.Info;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import org.springframework.context.annotation.Configuration;

@Configuration
@OpenAPIDefinition(info = @Info(title = "SuaOficina API", version = "1.0", description = "REST API for motorcycle repair shop management, covering clients, vehicles, inventory, service orders, public quotes, payments, reports, audit logging, and simulated fiscal documents.", contact = @Contact(name = "SuaOficina", email = "contato@suaoficina.example")))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, bearerFormat = "JWT", scheme = "bearer")
public class OpenApiConfig {
}
