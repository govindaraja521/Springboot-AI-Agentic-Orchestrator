package com.agentic.orchestrator.chat;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** conversationId is optional: omit it to start a new conversation. */
public record ChatRequest(@NotBlank String customerId, String conversationId,
                          @NotBlank @Size(max = 2000) String message) {
}