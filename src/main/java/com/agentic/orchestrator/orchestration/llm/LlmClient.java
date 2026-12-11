package com.agentic.orchestrator.orchestration.llm;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;
import java.util.function.Consumer;

/** Chat-completions style LLM access with tool calling. */
public interface LlmClient {

    /** tools may be null or empty to force a plain text answer. */
    LlmResult chat(List<JsonNode> messages, JsonNode tools);

    /** Same as chat, but passes text tokens to onToken as they arrive. */
    LlmResult chatStream(List<JsonNode> messages, JsonNode tools, Consumer<String> onToken);
}