package com.agentic.orchestrator.chat;

import java.util.List;
import java.util.Map;

/**
 * Result of one chat turn.
 *
 * @param status execution status, for example COMPLETED, PARTIALLY_COMPLETED, FAILED, CANCELLED
 * @param data   structured results of the tools that ran, so a client can show tables
 */
public record ChatResponse(String conversationId, String executionId, String answer, String status,
                           List<String> intents, List<ToolInfo> toolsCalled, List<ToolData> data,
                           List<PendingAction> pendingActions, List<String> unavailableServices,
                           boolean fallback, Usage usage) {

    public record ToolInfo(String tool, String domain, String status, long durationMs) {}

    public record ToolData(String tool, String domain, Object data) {}

    public record PendingAction(String approvalId, String tool, Map<String, Object> preview) {}

    public record Usage(int promptTokens, int completionTokens) {}
}