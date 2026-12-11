package com.agentic.orchestrator.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Base runtime exception carrying the HTTP status to return to the caller.
 */
public class OrchestratorException extends RuntimeException {

    private final HttpStatus status;

    public OrchestratorException(String message) {
        this(message, HttpStatus.INTERNAL_SERVER_ERROR, null);
    }

    public OrchestratorException(String message, HttpStatus status) {
        this(message, status, null);
    }

    public OrchestratorException(String message, HttpStatus status, Throwable cause) {
        super(message, cause);
        this.status = status;
    }

    public HttpStatus getStatus() {
        return status;
    }
}