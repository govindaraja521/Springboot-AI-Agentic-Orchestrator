package com.agentic.orchestrator.common.exception;

import org.springframework.http.HttpStatus;

/**
 * A domain workflow could not answer (timeout, outage). Retried for read-only tools
 * and counted by the circuit breaker.
 */
public class ServiceUnavailableException extends OrchestratorException {

    public ServiceUnavailableException(String message) {
        super(message, HttpStatus.SERVICE_UNAVAILABLE);
    }

    public ServiceUnavailableException(String message, Throwable cause) {
        super(message, HttpStatus.SERVICE_UNAVAILABLE, cause);
    }
}
