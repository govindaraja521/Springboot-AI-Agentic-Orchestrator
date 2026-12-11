package com.agentic.orchestrator.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * Pre-configured WebClient for the OpenAI-compatible endpoint.
 * Base URL and API key come from OpenAiProperties.
 */
@Configuration
public class OpenAiClientConfig {

    private final OpenAiProperties properties;

    public OpenAiClientConfig(OpenAiProperties properties) {
        this.properties = properties;
    }

    @Bean
    public WebClient openAiWebClient() {
        return WebClient.builder()
                .baseUrl(properties.getBaseUrl())
                .defaultHeader("Authorization", "Bearer " + properties.getApiKey())
                .defaultHeader("Content-Type", "application/json")
                .codecs(c -> c.defaultCodecs().maxInMemorySize(4 * 1024 * 1024))
                .build();
    }
}