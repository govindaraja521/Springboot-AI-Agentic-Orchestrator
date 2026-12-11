package com.agentic.orchestrator.orchestration;

import com.agentic.orchestrator.chat.ChatResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the sample queries against the real model and checks that it picks the expected tools.
 * Needs OPEN_AI_PASS_KEY, so it is skipped in normal builds.
 */
@SpringBootTest
@ActiveProfiles("test")
@TestPropertySource(properties = "openai.api-key=${OPEN_AI_PASS_KEY:}")
@EnabledIfEnvironmentVariable(named = "OPEN_AI_PASS_KEY", matches = ".+")
class LiveEvaluationTest {

    @Autowired Orchestrator orchestrator;
    @Autowired ObjectMapper mapper;

    @Test
    void modelPicksTheExpectedTools() throws Exception {
        List<String> misses = new ArrayList<>();
        try (InputStream in = getClass().getResourceAsStream("/eval/queries.json")) {
            JsonNode cases = mapper.readTree(in);
            for (JsonNode c : cases) {
                ChatResponse r = orchestrator.handle(c.get("customer").asText(), null, c.get("query").asText(), ChatEventSink.NONE);
                List<String> called = r.toolsCalled().stream().map(ChatResponse.ToolInfo::tool).toList();
                for (JsonNode expected : c.get("expectedTools")) {
                    if (!called.contains(expected.asText())) misses.add(c.get("query").asText() + " -> missing " + expected.asText() + ", called " + called);
                }
            }
        }
        assertTrue(misses.isEmpty(), String.join("\n", misses));
    }
}