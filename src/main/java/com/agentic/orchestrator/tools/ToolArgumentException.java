package com.agentic.orchestrator.tools;

/**
 * The LLM supplied arguments that do not match the tool schema.
 * The message is returned to the LLM so it can correct the call or ask the customer.
 */
public class ToolArgumentException extends RuntimeException {
    public ToolArgumentException(String message) {
        super(message);
    }
}
