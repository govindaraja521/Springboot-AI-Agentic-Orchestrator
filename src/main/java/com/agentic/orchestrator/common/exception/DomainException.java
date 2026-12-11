package com.agentic.orchestrator.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Business-rule failure inside a domain workflow (not found, not eligible, invalid input).
 * The message is safe to show to the customer and to the LLM. It never trips a circuit breaker.
 */
public class DomainException extends OrchestratorException {

    public DomainException(String message) {
        super(message, HttpStatus.BAD_REQUEST);
    }

    public DomainException(String message, HttpStatus status) {
        super(message, status);
    }

    public static DomainException notFound(String what) {
        return new DomainException(what + " was not found for this customer.", HttpStatus.NOT_FOUND);
    }

    public static DomainException conflict(String message) {
        return new DomainException(message, HttpStatus.CONFLICT);
    }
}
