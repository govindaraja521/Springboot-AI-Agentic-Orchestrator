package com.agentic.orchestrator.tools;

import java.util.Map;

/**
 * Metadata of one business capability the LLM may call.
 *
 * @param name                 unique tool name sent to the LLM
 * @param description          what the tool does and when to use it
 * @param domain               owning workflow, for example "transactions"
 * @param parameters           JSON schema of the arguments (customerId is never part of it)
 * @param readOnly             false for operations that change data
 * @param requiresConfirmation true when the customer must confirm before the tool runs
 * @param timeoutMs            per-attempt timeout, 0 means the configured default
 */
public record ToolSpec(String name, String description, String domain, Map<String, Object> parameters,
                       boolean readOnly, boolean requiresConfirmation, long timeoutMs) {
}
