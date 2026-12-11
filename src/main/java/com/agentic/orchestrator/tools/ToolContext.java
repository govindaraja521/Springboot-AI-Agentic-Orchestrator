package com.agentic.orchestrator.tools;

/**
 * Trusted caller information. The customer ID comes from the request, never from the LLM.
 */
public record ToolContext(String customerId, String conversationId, String executionId) {
}
