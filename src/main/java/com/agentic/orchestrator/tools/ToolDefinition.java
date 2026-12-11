package com.agentic.orchestrator.tools;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/**
 * One callable business capability. Implementations delegate to a domain service.
 */
public interface ToolDefinition {

    ToolSpec spec();

    /** Runs the capability. Arguments are already validated against the schema. */
    Object execute(ToolContext ctx, JsonNode args);

    /**
     * For write tools: validates the request and returns a human-readable preview of the change.
     * Throws a DomainException when the change is not allowed. Nothing is modified.
     */
    default Map<String, Object> preview(ToolContext ctx, JsonNode args) {
        throw new UnsupportedOperationException("Tool " + spec().name() + " has no preview");
    }
}
