package com.agentic.orchestrator.orchestration;

import com.agentic.orchestrator.chat.ChatResponse;
import com.agentic.orchestrator.chat.ChatResponse.PendingAction;
import com.agentic.orchestrator.chat.ChatResponse.ToolData;
import com.agentic.orchestrator.chat.ChatResponse.ToolInfo;
import com.agentic.orchestrator.chat.ChatResponse.Usage;
import com.agentic.orchestrator.chat.memory.ConversationService;
import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.orchestration.approval.ApprovalRequest;
import com.agentic.orchestrator.orchestration.approval.ApprovalService;
import com.agentic.orchestrator.orchestration.approval.ApprovalStatus;
import com.agentic.orchestrator.orchestration.execution.ExecutionStatus;
import com.agentic.orchestrator.orchestration.execution.ExecutionTracker;
import com.agentic.orchestrator.orchestration.execution.WorkflowExecution;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.regex.Pattern;

/**
 * Runs or cancels write actions after the customer's decision. The decision never passes through the LLM:
 * it comes from a button or from a plain "yes" / "cancel" message.
 */
@Service
public class ConfirmationService {

    private static final Pattern YES = Pattern.compile(
            "^\\s*(yes|y|yep|yeah|sure|confirm|confirmed|ok|okay|proceed|go ahead|do it|please proceed|approve|yes please|yes confirm)\\s*[.!]*\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern NO = Pattern.compile(
            "^\\s*(no|n|nope|cancel|stop|abort|never mind|nevermind|don't|do not|no thanks|cancel it)\\s*[.!]*\\s*$",
            Pattern.CASE_INSENSITIVE);

    private final ApprovalService approvals;
    private final ToolExecutor toolExecutor;
    private final ExecutionTracker tracker;
    private final ConversationService conversations;
    private final ObjectMapper mapper;

    public ConfirmationService(ApprovalService approvals, ToolExecutor toolExecutor, ExecutionTracker tracker,
                               ConversationService conversations, ObjectMapper mapper) {
        this.approvals = approvals;
        this.toolExecutor = toolExecutor;
        this.tracker = tracker;
        this.conversations = conversations;
        this.mapper = mapper;
    }

    public static boolean isYes(String message) {
        return message != null && YES.matcher(message).matches();
    }

    public static boolean isNo(String message) {
        return message != null && NO.matcher(message).matches();
    }

    public ChatResponse confirm(String customerId, String conversationId, List<ApprovalRequest> list, String userMessage) {
        WorkflowExecution exe = tracker.start(conversationId, customerId, userMessage);
        tracker.status(exe, ExecutionStatus.APPROVED);
        tracker.status(exe, ExecutionStatus.RUNNING);

        List<String> lines = new ArrayList<>();
        List<ToolInfo> infos = new ArrayList<>();
        List<ToolData> data = new ArrayList<>();
        List<String> unavailable = new ArrayList<>();
        int ok = 0;
        int failed = 0;
        for (ApprovalRequest a : list) {
            String action = actionOf(a);
            if (!approvals.decide(a.getId(), customerId, ApprovalStatus.CONFIRMED, null)) {
                lines.add("The request \"" + action + "\" was already handled.");
                continue;
            }
            ToolResult r = toolExecutor.executeApproved(a, exe.getId());
            infos.add(new ToolInfo(r.toolName(), r.domain(), r.status(), r.durationMs()));
            if (r.isSuccess()) {
                ok++;
                approvals.recordResult(a.getId(), customerId, ApprovalStatus.CONFIRMED, String.valueOf(json(r.data())));
                data.add(new ToolData(r.toolName(), r.domain(), r.data()));
                lines.add("Done: " + action + "." + details(r.data()));
            } else {
                failed++;
                if (r.isUnavailable()) unavailable.add(r.domain());
                approvals.recordResult(a.getId(), customerId, ApprovalStatus.FAILED, r.error());
                lines.add("I could not complete \"" + action + "\": " + r.error());
            }
        }
        String answer = String.join("\n", lines);
        ExecutionStatus status = failed == 0 ? ExecutionStatus.COMPLETED : ok == 0 ? ExecutionStatus.FAILED : ExecutionStatus.PARTIALLY_COMPLETED;
        tracker.finish(exe, status, "CONFIRM_ACTION", 0, 0, failed == 0 ? null : answer);
        conversations.append(conversationId, "user", userMessage, null);
        conversations.append(conversationId, "assistant", answer, null);
        return new ChatResponse(conversationId, exe.getId(), answer, status.name(), List.of("CONFIRM_ACTION"), infos, data,
                List.of(), unavailable, false, new Usage(0, 0));
    }

    public ChatResponse cancel(String customerId, String conversationId, List<ApprovalRequest> list, String userMessage) {
        WorkflowExecution exe = tracker.start(conversationId, customerId, userMessage);
        List<String> lines = new ArrayList<>();
        for (ApprovalRequest a : list) {
            if (approvals.decide(a.getId(), customerId, ApprovalStatus.CANCELLED, null)) {
                lines.add("Cancelled: " + actionOf(a) + ". Nothing was changed.");
            }
        }
        if (lines.isEmpty()) lines.add("There was nothing waiting for confirmation.");
        String answer = String.join("\n", lines);
        tracker.finish(exe, ExecutionStatus.CANCELLED, "CANCEL_ACTION", 0, 0, null);
        conversations.append(conversationId, "user", userMessage, null);
        conversations.append(conversationId, "assistant", answer, null);
        return new ChatResponse(conversationId, exe.getId(), answer, ExecutionStatus.CANCELLED.name(), List.of("CANCEL_ACTION"),
                List.of(), List.of(), List.of(), List.of(), false, new Usage(0, 0));
    }

    /** Button flow: decide a single approval by ID. */
    public ChatResponse decide(String customerId, String approvalId, boolean confirm) {
        ApprovalRequest a = approvals.find(approvalId, customerId);
        if (a == null) throw new DomainException("Approval not found for this customer.", HttpStatus.NOT_FOUND);
        String msg = confirm ? "Confirm" : "Cancel";
        List<ApprovalRequest> one = approvals.pending(customerId, a.getConversationId()).stream()
                .filter(x -> x.getId().equals(approvalId)).toList();
        if (one.isEmpty()) {
            throw DomainException.conflict("This request is no longer waiting for confirmation (" + a.getStatus() + ").");
        }
        return confirm ? confirm(customerId, a.getConversationId(), one, msg) : cancel(customerId, a.getConversationId(), one, msg);
    }

    public List<PendingAction> toPending(List<ApprovalRequest> list) {
        List<PendingAction> out = new ArrayList<>();
        for (ApprovalRequest a : list) {
            out.add(new PendingAction(a.getId(), a.getToolName(), previewOf(a)));
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> previewOf(ApprovalRequest a) {
        try {
            return mapper.readValue(a.getPreview(), Map.class);
        } catch (Exception e) {
            return Map.of("action", a.getToolName());
        }
    }

    private String actionOf(ApprovalRequest a) {
        Object action = previewOf(a).get("action");
        return action == null ? a.getToolName() : action.toString();
    }

    private String details(Object result) {
        try {
            JsonNode n = mapper.valueToTree(result);
            if (n.has("refund")) n = n.get("refund");
            List<String> parts = new ArrayList<>();
            n.fields().forEachRemaining(e -> {
                if (e.getValue().isValueNode() && parts.size() < 5) parts.add(e.getKey() + ": " + e.getValue().asText());
            });
            return parts.isEmpty() ? "" : " (" + String.join(", ", parts) + ")";
        } catch (Exception e) {
            return "";
        }
    }

    private String json(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (Exception e) {
            return "{}";
        }
    }
}