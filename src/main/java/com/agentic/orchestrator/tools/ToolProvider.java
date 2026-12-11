package com.agentic.orchestrator.tools;

import java.util.List;

/**
 * Implemented by each domain workflow. Registering a new service means adding a
 * ToolProvider bean. The orchestrator core does not change.
 */
public interface ToolProvider {

    List<ToolDefinition> tools();
}
