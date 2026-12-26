package com.rentmate.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI rentMateOpenApi() {
        return new OpenAPI()
                .info(
                        new Info()
                                .title("RentMate AI Core API")
                                .version("v1")
                                .description(
                                        "Global-ready rental marketplace API backed by MongoDB Atlas, launching in India."));
    }
}
