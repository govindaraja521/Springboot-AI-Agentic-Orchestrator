package com.agentic.orchestrator.orchestration;

import java.util.Map;

/**
 * Outcome of one tool call.
 * Status values: SUCCESS, AWAITING_CONFIRMATION, INVALID, FAILED (business rule), UNAVAILABLE (service problem), UNKNOWN_TOOL.
 */
public record ToolResult(String callId, String toolName, String domain, String status, Object data, String error,
                         long durationMs, String approvalId, Map<String, Object> preview) {

    public boolean isUnavailable() {
        return "UNAVAILABLE".equals(status);
    }

    public boolean isSuccess() {
        return "SUCCESS".equals(status);
    }
}