package com.agentic.orchestrator.orchestration.llm;

/** The LLM could not be reached or answered with an error. The orchestrator falls back to a menu. */
public class LlmUnavailableException extends RuntimeException {
    public LlmUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }

    public LlmUnavailableException(String message) {
        super(message);
    }
}