package com.agentic.orchestrator.orchestration;

import com.agentic.orchestrator.chat.ChatResponse;
import com.agentic.orchestrator.chat.ChatResponse.*;
import com.agentic.orchestrator.chat.memory.Conversation;
import com.agentic.orchestrator.chat.memory.ConversationService;
import com.agentic.orchestrator.common.CustomerDirectory;
import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.config.BankFlowProperties;
import com.agentic.orchestrator.orchestration.approval.ApprovalRequest;
import com.agentic.orchestrator.orchestration.approval.ApprovalService;
import com.agentic.orchestrator.orchestration.execution.ExecutionStatus;
import com.agentic.orchestrator.orchestration.execution.ExecutionTracker;
import com.agentic.orchestrator.orchestration.execution.WorkflowExecution;
import com.agentic.orchestrator.orchestration.llm.LlmClient;
import com.agentic.orchestrator.orchestration.llm.LlmResult;
import com.agentic.orchestrator.orchestration.llm.LlmToolCall;
import com.agentic.orchestrator.orchestration.llm.LlmUnavailableException;
import com.agentic.orchestrator.tools.ToolContext;
import com.agentic.orchestrator.tools.ToolDefinition;
import com.agentic.orchestrator.tools.ToolRegistry;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Runs one chat turn. The LLM decides which tools to call (intent detection, multi-intent splitting and tool
 * selection happen in that decision). The orchestrator validates the calls, injects the trusted customer ID,
 * runs the calls of a step in parallel, feeds the results back, and repeats until the LLM answers. A call that
 * needs the output of another call therefore runs in a later step.
 */
@Service
public class Orchestrator {

    private static final Logger log = LoggerFactory.getLogger(Orchestrator.class);
    private static final int MAX_CALLS_PER_ROUND = 8;
    private static final int MAX_TOOL_MESSAGE_CHARS = 12000;

    private final LlmClient llm;
    private final ToolRegistry registry;
    private final ToolExecutor toolExecutor;
    private final ConversationService conversations;
    private final ExecutionTracker tracker;
    private final ApprovalService approvals;
    private final ConfirmationService confirmations;
    private final CustomerDirectory customers;
    private final BankFlowProperties props;
    private final ObjectMapper mapper;

    public Orchestrator(LlmClient llm, ToolRegistry registry, ToolExecutor toolExecutor, ConversationService conversations,
                        ExecutionTracker tracker, ApprovalService approvals, ConfirmationService confirmations,
                        CustomerDirectory customers, BankFlowProperties props, ObjectMapper mapper) {
        this.llm = llm;
        this.registry = registry;
        this.toolExecutor = toolExecutor;
        this.conversations = conversations;
        this.tracker = tracker;
        this.approvals = approvals;
        this.confirmations = confirmations;
        this.customers = customers;
        this.props = props;
        this.mapper = mapper;
    }

    public ChatResponse handle(String customerId, String conversationId, String rawMessage, ChatEventSink sink) {
        long started = System.nanoTime();
        if (!customers.exists(customerId)) throw new DomainException("Customer not found.", HttpStatus.NOT_FOUND);
        String message = SensitiveDataFilter.mask(rawMessage.trim());
        Conversation conv = conversations.open(customerId, conversationId, message);

        // A plain "yes" or "cancel" while something waits for confirmation never goes to the LLM.
        List<ApprovalRequest> pending = approvals.pending(customerId, conv.getId());
        if (!pending.isEmpty() && ConfirmationService.isYes(message)) {
            sink.status("Applying the confirmed change");
            return confirmations.confirm(customerId, conv.getId(), pending, message);
        }
        if (!pending.isEmpty() && ConfirmationService.isNo(message)) {
            return confirmations.cancel(customerId, conv.getId(), pending, message);
        }

        WorkflowExecution exe = tracker.start(conv.getId(), customerId, message);
        MDC.put("executionId", exe.getId());
        try {
            tracker.status(exe, ExecutionStatus.PLANNING);
            ToolContext ctx = new ToolContext(customerId, conv.getId(), exe.getId());

            List<JsonNode> messages = new ArrayList<>();
            messages.add(msg("system", SystemPrompt.build(pending)));
            for (ConversationService.HistoryItem h : conversations.history(conv.getId())) {
                messages.add(msg(h.role(), h.content()));
            }
            messages.add(msg("user", message));
            conversations.append(conv.getId(), "user", message, null);

            ArrayNode tools = registry.toOpenAiTools();
            List<ToolResult> all = new ArrayList<>();
            int promptTokens = 0;
            int completionTokens = 0;
            String answer = null;

            try {
                for (int round = 1; round <= props.getMaxToolRounds() + 1; round++) {
                    boolean lastChance = round > props.getMaxToolRounds();
                    sink.status(round == 1 ? "Understanding your request" : "Preparing the answer");
                    LlmResult r = lastChance ? llm.chat(messages, null) : call(messages, tools, sink);
                    promptTokens += r.promptTokens();
                    completionTokens += r.completionTokens();
                    if (!r.hasToolCalls()) {
                        answer = r.content();
                        break;
                    }
                    messages.add(r.assistantMessage());
                    List<ToolResult> results = runRound(ctx, round, r.toolCalls(), exe, sink);
                    all.addAll(results);
                    for (ToolResult tr : results) {
                        messages.add(toolMessage(tr));
                    }
                }
            } catch (LlmUnavailableException e) {
                log.warn("LLM unavailable: {}", e.getMessage());
                return fallback(conv.getId(), exe, all, promptTokens, completionTokens, e.getMessage());
            }

            if (answer == null || answer.isBlank()) {
                return fallback(conv.getId(), exe, all, promptTokens, completionTokens, "The assistant could not produce an answer.");
            }
            return complete(conv.getId(), exe, customerId, answer, all, promptTokens, completionTokens, started);
        } catch (RuntimeException e) {
            log.error("Chat turn failed", e);
            tracker.finish(exe, ExecutionStatus.FAILED, null, 0, 0, e.getMessage());
            throw e;
        } finally {
            MDC.remove("executionId");
        }
    }

    private LlmResult call(List<JsonNode> messages, ArrayNode tools, ChatEventSink sink) {
        return sink == ChatEventSink.NONE ? llm.chat(messages, tools) : llm.chatStream(messages, tools, sink::token);
    }

    private List<ToolResult> runRound(ToolContext ctx, int round, List<LlmToolCall> calls, WorkflowExecution exe, ChatEventSink sink) {
        List<ToolCallRequest> run = new ArrayList<>();
        List<ToolResult> skipped = new ArrayList<>();
        for (int i = 0; i < calls.size(); i++) {
            LlmToolCall c = calls.get(i);
            if (i < MAX_CALLS_PER_ROUND) {
                run.add(new ToolCallRequest(c.id(), c.name(), c.arguments()));
            } else {
                skipped.add(new ToolResult(c.id(), c.name(), "unknown", "INVALID", null,
                        "Too many tool calls in one step. Ask again with fewer items.", 0, null, null));
            }
        }
        tracker.status(exe, ExecutionStatus.APPROVED);
        tracker.status(exe, ExecutionStatus.RUNNING);
        sink.status("Running: " + run.stream().map(ToolCallRequest::toolName).collect(Collectors.joining(", ")));
        List<ToolResult> results = new ArrayList<>(toolExecutor.executeRound(ctx, round, run));
        results.addAll(skipped);
        return results;
    }

    private ChatResponse complete(String conversationId, WorkflowExecution exe, String customerId, String answer,
                                  List<ToolResult> all, int promptTokens, int completionTokens, long started) {
        answer = answer.replaceAll("(?s)\\n*\\[?(Internal context|Data (used|behind))[^\\n]*$", "").trim();
        List<String> unavailable = all.stream().filter(ToolResult::isUnavailable).map(ToolResult::domain).distinct().toList();
        if (!unavailable.isEmpty()) {
            answer += "\n\nNote: I could not retrieve information from the following service(s): "
                    + String.join(", ", unavailable) + ". Everything above comes from the services that responded. Please try again later for the rest.";
        }
        boolean anySuccess = all.stream().anyMatch(t -> t.isSuccess() || "AWAITING_CONFIRMATION".equals(t.status()));
        ExecutionStatus status = unavailable.isEmpty() ? ExecutionStatus.COMPLETED
                : anySuccess ? ExecutionStatus.PARTIALLY_COMPLETED : ExecutionStatus.FAILED;
        List<String> intents = all.stream().map(ToolResult::toolName).distinct().map(Orchestrator::intentOf).toList();

        List<ApprovalRequest> pendingNow = approvals.pending(customerId, conversationId);
        List<ToolData> data = all.stream().filter(ToolResult::isSuccess).map(t -> new ToolData(t.toolName(), t.domain(), t.data())).toList();
        List<ToolInfo> infos = all.stream().map(t -> new ToolInfo(t.toolName(), t.domain(), t.status(), t.durationMs())).toList();

        tracker.finish(exe, status, String.join(",", intents), promptTokens, completionTokens,
                unavailable.isEmpty() ? null : "Unavailable: " + unavailable);
        conversations.append(conversationId, "assistant", answer, toolContext(all));
        long totalMs = (System.nanoTime() - started) / 1_000_000;
        log.info("chat customer={} execution={} intents={} tools={} status={} latencyMs={} promptTokens={} completionTokens={}",
                customerId, exe.getId(), intents, all.stream().map(ToolResult::toolName).toList(), status, totalMs,
                promptTokens, completionTokens);
        return new ChatResponse(conversationId, exe.getId(), answer, status.name(), intents, infos, data,
                confirmations.toPending(pendingNow), unavailable, false, new Usage(promptTokens, completionTokens));
    }

    private ChatResponse fallback(String conversationId, WorkflowExecution exe, List<ToolResult> all, int pt, int ct, String reason) {
        String answer = "I could not process that request right now. Here is what I can help with:\n\n" + menu()
                + "\nTry one of these, or rephrase your request.";
        tracker.finish(exe, ExecutionStatus.FAILED, null, pt, ct, reason);
        conversations.append(conversationId, "assistant", answer, null);
        List<ToolInfo> infos = all.stream().map(t -> new ToolInfo(t.toolName(), t.domain(), t.status(), t.durationMs())).toList();
        return new ChatResponse(conversationId, exe.getId(), answer, ExecutionStatus.FAILED.name(), List.of(), infos, List.of(),
                List.of(), List.of(), true, new Usage(pt, ct));
    }

    /** Menu of supported actions, built from the registered tools so new services show up automatically. */
    String menu() {
        Map<String, List<String>> byDomain = new TreeMap<>();
        for (ToolDefinition t : registry.all()) {
            String d = t.spec().description();
            int dot = d.indexOf('.');
            String first = dot > 0 ? d.substring(0, dot) : d;
            byDomain.computeIfAbsent(t.spec().domain(), k -> new ArrayList<>()).add(first);
        }
        StringBuilder sb = new StringBuilder();
        byDomain.forEach((domain, items) -> {
            sb.append("**").append(Character.toUpperCase(domain.charAt(0))).append(domain.substring(1)).append("**\n");
            items.stream().limit(4).forEach(i -> sb.append("- ").append(i).append('\n'));
        });
        return sb.toString();
    }

    private ObjectNode msg(String role, String content) {
        ObjectNode n = mapper.createObjectNode();
        n.put("role", role);
        n.put("content", content);
        return n;
    }

    /** Tool output goes back to the LLM as data: masked, size-limited and labelled with a status. */
    private ObjectNode toolMessage(ToolResult r) {
        ObjectNode body = mapper.createObjectNode();
        body.put("status", r.status());
        if (r.data() != null) body.set("data", mapper.valueToTree(r.data()));
        if (r.error() != null) body.put("message", r.error());
        if ("AWAITING_CONFIRMATION".equals(r.status())) {
            body.set("preview", mapper.valueToTree(r.preview()));
            body.put("instruction", "Not executed yet. Show this preview to the customer and ask them to reply yes to confirm or cancel to stop.");
        }
        String text = SensitiveDataFilter.mask(body.toString());
        if (text.length() > MAX_TOOL_MESSAGE_CHARS) {
            text = text.substring(0, MAX_TOOL_MESSAGE_CHARS) + "... [truncated]";
        }
        ObjectNode n = mapper.createObjectNode();
        n.put("role", "tool");
        n.put("tool_call_id", r.callId());
        n.put("content", text);
        return n;
    }

    /** Compact record of what the tools returned, stored with the answer so follow-ups can refer to it. */
    private String toolContext(List<ToolResult> all) {
        StringBuilder sb = new StringBuilder();
        for (ToolResult r : all) {
            if (!r.isSuccess() || r.data() == null) continue;
            String s = SensitiveDataFilter.mask(toJson(r.data()));
            if (s.length() > 1500) s = s.substring(0, 1500) + "...";
            if (sb.length() + s.length() > 5000) break;
            sb.append(r.toolName()).append(": ").append(s).append("; ");
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private String toJson(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (Exception e) {
            return String.valueOf(o);
        }
    }

    static String intentOf(String toolName) {
        return toolName.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toUpperCase();
    }
}