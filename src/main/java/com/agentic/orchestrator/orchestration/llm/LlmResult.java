package com.agentic.orchestrator.orchestration.llm;

import com.fasterxml.jackson.databind.node.ObjectNode;

import java.util.List;

/**
 * One LLM answer: either text or tool calls.
 *
 * @param assistantMessage the message to append to the conversation when tool calls were requested
 */
public record LlmResult(String content, List<LlmToolCall> toolCalls, ObjectNode assistantMessage,
                        int promptTokens, int completionTokens) {

    public boolean hasToolCalls() {
        return toolCalls != null && !toolCalls.isEmpty();
    }
}