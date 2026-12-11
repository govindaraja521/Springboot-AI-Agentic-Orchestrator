package com.agentic.orchestrator.orchestration;

/** A tool call to run, as requested by the LLM. */
public record ToolCallRequest(String callId, String toolName, String rawArguments) {
}