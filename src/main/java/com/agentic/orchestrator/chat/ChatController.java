package com.agentic.orchestrator.chat;

import com.agentic.orchestrator.chat.memory.Conversation;
import com.agentic.orchestrator.chat.memory.ConversationMessage;
import com.agentic.orchestrator.chat.memory.ConversationService;
import com.agentic.orchestrator.common.dto.ApiResponse;
import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.common.exception.OrchestratorException;
import com.agentic.orchestrator.orchestration.ChatEventSink;
import com.agentic.orchestrator.orchestration.ConfirmationService;
import com.agentic.orchestrator.orchestration.Orchestrator;
import com.agentic.orchestrator.orchestration.execution.ExecutionTracker;
import com.agentic.orchestrator.orchestration.execution.WorkflowExecution;
import com.agentic.orchestrator.orchestration.execution.WorkflowStepExecution;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final Logger log = LoggerFactory.getLogger(ChatController.class);

    private final Orchestrator orchestrator;
    private final ConfirmationService confirmations;
    private final ConversationService conversations;
    private final ExecutionTracker tracker;
    private final ExecutorService executor;

    public ChatController(Orchestrator orchestrator, ConfirmationService confirmations, ConversationService conversations,
                          ExecutionTracker tracker, ExecutorService toolExecutor) {
        this.orchestrator = orchestrator;
        this.confirmations = confirmations;
        this.conversations = conversations;
        this.tracker = tracker;
        this.executor = toolExecutor;
    }

    @PostMapping
    public ApiResponse<ChatResponse> chat(@Valid @RequestBody ChatRequest req) {
        return ApiResponse.ok(orchestrator.handle(req.customerId(), req.conversationId(), req.message(), ChatEventSink.NONE));
    }

    /** Server-sent events: "status" while tools run, "token" for answer text, then "done" with the full response. */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody ChatRequest req) {
        SseEmitter emitter = new SseEmitter(180_000L);
        executor.submit(() -> {
            ChatEventSink sink = new ChatEventSink() {
                @Override public void token(String text) { send(emitter, "token", text); }
                @Override public void status(String message) { send(emitter, "status", message); }
            };
            try {
                ChatResponse r = orchestrator.handle(req.customerId(), req.conversationId(), req.message(), sink);
                send(emitter, "done", r);
                emitter.complete();
            } catch (OrchestratorException e) {
                send(emitter, "error", e.getMessage());
                emitter.complete();
            } catch (Exception e) {
                log.error("Streaming chat failed", e);
                send(emitter, "error", "Something went wrong. Please try again.");
                emitter.complete();
            }
        });
        return emitter;
    }

    @PostMapping("/approvals/{approvalId}/confirm")
    public ApiResponse<ChatResponse> confirm(@PathVariable String approvalId, @RequestParam String customerId) {
        return ApiResponse.ok(confirmations.decide(customerId, approvalId, true));
    }

    @PostMapping("/approvals/{approvalId}/cancel")
    public ApiResponse<ChatResponse> cancel(@PathVariable String approvalId, @RequestParam String customerId) {
        return ApiResponse.ok(confirmations.decide(customerId, approvalId, false));
    }

    @GetMapping("/conversations")
    public ApiResponse<List<Conversation>> conversations(@RequestParam String customerId) {
        return ApiResponse.ok(conversations.recent(customerId));
    }

    @GetMapping("/conversations/{conversationId}/messages")
    public ApiResponse<List<Map<String, Object>>> messages(@PathVariable String conversationId, @RequestParam String customerId) {
        List<ConversationMessage> list = conversations.messagesOf(customerId, conversationId);
        return ApiResponse.ok(list.stream().map(m -> {
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("role", m.getRole());
            o.put("content", m.getContent());
            o.put("createdAt", m.getCreatedAt());
            return o;
        }).toList());
    }

    @GetMapping("/executions/{executionId}")
    public ApiResponse<Map<String, Object>> execution(@PathVariable String executionId, @RequestParam String customerId) {
        WorkflowExecution e = tracker.find(executionId, customerId);
        if (e == null) throw new DomainException("Execution not found for this customer.", HttpStatus.NOT_FOUND);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("executionId", e.getId());
        out.put("status", e.getStatus());
        out.put("intents", e.getIntents());
        out.put("promptTokens", e.getPromptTokens());
        out.put("completionTokens", e.getCompletionTokens());
        out.put("startedAt", e.getStartedAt());
        out.put("completedAt", e.getCompletedAt());
        out.put("steps", tracker.stepsOf(executionId).stream().map(WorkflowStepExecution::getToolName).toList());
        return ApiResponse.ok(out);
    }

    private static void send(SseEmitter emitter, String name, Object data) {
        try {
            if (data instanceof String s) {
                emitter.send(SseEmitter.event().name(name).data(s));
            } else {
                emitter.send(SseEmitter.event().name(name).data(data, MediaType.APPLICATION_JSON));
            }
        } catch (IOException | IllegalStateException e) {
            log.debug("SSE client went away: {}", e.getMessage());
        }
    }
}