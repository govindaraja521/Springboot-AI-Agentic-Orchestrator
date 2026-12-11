package com.agentic.orchestrator.orchestration.execution;

import com.agentic.orchestrator.common.state.KeyValueStore;
import com.agentic.orchestrator.config.BankFlowProperties;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Persists workflow executions and steps and keeps the live status in the short-lived store.
 */
@Service
public class ExecutionTracker {

    private final WorkflowExecutionRepository executions;
    private final WorkflowStepExecutionRepository steps;
    private final KeyValueStore store;
    private final BankFlowProperties props;

    public ExecutionTracker(WorkflowExecutionRepository executions, WorkflowStepExecutionRepository steps,
                            KeyValueStore store, BankFlowProperties props) {
        this.executions = executions;
        this.steps = steps;
        this.store = store;
        this.props = props;
    }

    public WorkflowExecution start(String conversationId, String customerId, String userMessage) {
        WorkflowExecution e = new WorkflowExecution();
        e.setId("EXE-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase());
        e.setConversationId(conversationId);
        e.setCustomerId(customerId);
        e.setUserMessage(userMessage.length() > 4000 ? userMessage.substring(0, 4000) : userMessage);
        e.setStatus(ExecutionStatus.PENDING);
        e.setStartedAt(Instant.now());
        executions.save(e);
        publish(e);
        return e;
    }

    public void status(WorkflowExecution e, ExecutionStatus status) {
        e.setStatus(status);
        executions.save(e);
        publish(e);
    }

    public void finish(WorkflowExecution e, ExecutionStatus status, String intents, int promptTokens,
                       int completionTokens, String error) {
        e.setStatus(status);
        e.setIntents(intents == null ? null : (intents.length() > 400 ? intents.substring(0, 400) : intents));
        e.setPromptTokens(promptTokens);
        e.setCompletionTokens(completionTokens);
        e.setCompletedAt(Instant.now());
        e.setError(error == null ? null : (error.length() > 500 ? error.substring(0, 500) : error));
        executions.save(e);
        publish(e);
    }

    public void recordStep(String executionId, int round, String tool, String domain, String args, String status,
                           long durationMs, String summary, String error) {
        WorkflowStepExecution s = new WorkflowStepExecution();
        s.setExecutionId(executionId);
        s.setRoundNo(round);
        s.setToolName(tool);
        s.setDomain(domain);
        s.setArguments(cut(args, 4000));
        s.setStatus(status);
        s.setDurationMs(durationMs);
        s.setResultSummary(cut(summary, 500));
        s.setError(cut(error, 500));
        s.setStartedAt(Instant.now().minusMillis(durationMs));
        steps.save(s);
    }

    public WorkflowExecution find(String executionId, String customerId) {
        return executions.findByIdAndCustomerId(executionId, customerId).orElse(null);
    }

    public List<WorkflowStepExecution> stepsOf(String executionId) {
        return steps.findByExecutionIdOrderByIdAsc(executionId);
    }

    private void publish(WorkflowExecution e) {
        store.put("exec:" + e.getId(), e.getCustomerId() + "|" + e.getStatus(),
                Duration.ofSeconds(props.getExecutionStatusTtlSeconds()));
    }

    private static String cut(String s, int max) {
        return s == null ? null : s.length() > max ? s.substring(0, max) : s;
    }
}