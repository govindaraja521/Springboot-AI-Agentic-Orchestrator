package com.agentic.orchestrator.orchestration.llm;

/** A tool call requested by the LLM. Arguments are the raw JSON text the model produced. */
public record LlmToolCall(String id, String name, String arguments) {
}