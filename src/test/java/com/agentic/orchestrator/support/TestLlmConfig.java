package com.agentic.orchestrator.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

@TestConfiguration
public class TestLlmConfig {

    @Bean
    @Primary
    public ScriptedLlm scriptedLlm() {
        return new ScriptedLlm();
    }
}