package com.agentic.orchestrator;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point of the LLM-driven orchestrator.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class AgenticOrchestratorApplication {

    public static void main(String[] args) {
        SpringApplication.run(AgenticOrchestratorApplication.class, args);
    }
}