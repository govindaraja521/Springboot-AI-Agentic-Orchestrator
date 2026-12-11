package com.agentic.orchestrator.orchestration;

import com.agentic.orchestrator.audit.AuditService;
import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.common.exception.OrchestratorException;
import com.agentic.orchestrator.common.exception.ServiceUnavailableException;
import com.agentic.orchestrator.config.BankFlowProperties;
import com.agentic.orchestrator.orchestration.approval.ApprovalRequest;
import com.agentic.orchestrator.orchestration.approval.ApprovalService;
import com.agentic.orchestrator.orchestration.execution.ExecutionTracker;
import com.agentic.orchestrator.tools.*;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.retry.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.Callable;

/**
 * Validates and runs the tool calls of one round. Calls of a round are independent of each other,
 * so they run in parallel. Read tools run with timeout, retry and circuit breaker. Write tools are
 * never run here: they are turned into a pending approval for the customer to confirm.
 */
@Component
public class ToolExecutor {

    private static final Logger log = LoggerFactory.getLogger(ToolExecutor.class);

    private final ToolRegistry registry;
    private final ToolArgumentValidator validator;
    private final ResilienceProvider resilience;
    private final FaultInjectionService faults;
    private final ApprovalService approvals;
    private final ExecutionTracker tracker;
    private final AuditService audit;
    private final ExecutorService executor;
    private final BankFlowProperties props;
    private final ObjectMapper mapper;

    public ToolExecutor(ToolRegistry registry, ToolArgumentValidator validator, ResilienceProvider resilience,
                        FaultInjectionService faults, ApprovalService approvals, ExecutionTracker tracker,
                        AuditService audit, ExecutorService toolExecutor, BankFlowProperties props, ObjectMapper mapper) {
        this.registry = registry;
        this.validator = validator;
        this.resilience = resilience;
        this.faults = faults;
        this.approvals = approvals;
        this.tracker = tracker;
        this.audit = audit;
        this.executor = toolExecutor;
        this.props = props;
        this.mapper = mapper;
    }

    /** Runs all calls of one round in parallel and returns the results in the order of the calls. */
    public List<ToolResult> executeRound(ToolContext ctx, int round, List<ToolCallRequest> calls) {
        List<CompletableFuture<ToolResult>> futures = calls.stream()
                .map(c -> CompletableFuture.supplyAsync(() -> executeOne(ctx, round, c), executor))
                .toList();
        List<ToolResult> out = new ArrayList<>();
        for (int i = 0; i < futures.size(); i++) {
            try {
                out.add(futures.get(i).join());
            } catch (CompletionException e) {
                ToolCallRequest c = calls.get(i);
                log.error("Unexpected tool failure {}", c.toolName(), e.getCause());
                out.add(new ToolResult(c.callId(), c.toolName(), "unknown", "UNAVAILABLE", null,
                        "The service could not complete this request.", 0, null, null));
            }
        }
        return out;
    }

    /** Runs a write tool that the customer has confirmed. No retries: a write must not run twice. */
    public ToolResult executeApproved(ApprovalRequest approval, String executionId) {
        ToolContext ctx = new ToolContext(approval.getCustomerId(), approval.getConversationId(), executionId);
        ToolDefinition tool = registry.find(approval.getToolName()).orElse(null);
        long start = System.nanoTime();
        if (tool == null) {
            return new ToolResult(approval.getId(), approval.getToolName(), "unknown", "UNKNOWN_TOOL", null, "Unknown action.", 0, null, null);
        }
        ToolSpec spec = tool.spec();
        try {
            JsonNode args = mapper.readTree(approval.getArguments());
            Object data = runWithTimeout(tool, ctx, args, timeoutOf(spec));
            return finish(ctx, 1, spec, approval.getArguments(), new ToolResult(approval.getId(), spec.name(), spec.domain(),
                    "SUCCESS", data, null, ms(start), null, null));
        } catch (DomainException e) {
            return finish(ctx, 1, spec, approval.getArguments(), new ToolResult(approval.getId(), spec.name(), spec.domain(),
                    "FAILED", null, e.getMessage(), ms(start), null, null));
        } catch (JsonProcessingException | RuntimeException e) {
            log.warn("Approved action {} failed: {}", spec.name(), e.toString());
            return finish(ctx, 1, spec, approval.getArguments(), new ToolResult(approval.getId(), spec.name(), spec.domain(),
                    "UNAVAILABLE", null, "The " + spec.domain() + " service could not complete the request.", ms(start), null, null));
        }
    }

    private ToolResult executeOne(ToolContext ctx, int round, ToolCallRequest call) {
        long start = System.nanoTime();
        ToolDefinition tool = registry.find(call.toolName()).orElse(null);
        if (tool == null) {
            return finish(ctx, round, null, call.rawArguments(), new ToolResult(call.callId(), call.toolName(), "unknown",
                    "UNKNOWN_TOOL", null, "No such tool: " + call.toolName(), ms(start), null, null), call.toolName());
        }
        ToolSpec spec = tool.spec();
        JsonNode args;
        try {
            JsonNode raw = call.rawArguments() == null || call.rawArguments().isBlank() ? null : mapper.readTree(call.rawArguments());
            args = validator.validate(spec, raw);
        } catch (ToolArgumentException e) {
            return finish(ctx, round, spec, call.rawArguments(), new ToolResult(call.callId(), spec.name(), spec.domain(),
                    "INVALID", null, e.getMessage(), ms(start), null, null));
        } catch (JsonProcessingException e) {
            return finish(ctx, round, spec, call.rawArguments(), new ToolResult(call.callId(), spec.name(), spec.domain(),
                    "INVALID", null, "Arguments are not valid JSON.", ms(start), null, null));
        }

        String argsJson = args.toString();
        try {
            if (spec.requiresConfirmation()) {
                Map<String, Object> preview = tool.preview(ctx, args);
                ApprovalRequest a = approvals.create(ctx.customerId(), ctx.conversationId(), spec.name(), argsJson,
                        mapper.writeValueAsString(preview));
                return finish(ctx, round, spec, argsJson, new ToolResult(call.callId(), spec.name(), spec.domain(),
                        "AWAITING_CONFIRMATION", null, null, ms(start), a.getId(), preview));
            }
            Object data = runRead(spec, tool, ctx, args);
            return finish(ctx, round, spec, argsJson, new ToolResult(call.callId(), spec.name(), spec.domain(),
                    "SUCCESS", data, null, ms(start), null, null));
        } catch (DomainException e) {
            return finish(ctx, round, spec, argsJson, new ToolResult(call.callId(), spec.name(), spec.domain(),
                    "FAILED", null, e.getMessage(), ms(start), null, null));
        } catch (CallNotPermittedException e) {
            return finish(ctx, round, spec, argsJson, new ToolResult(call.callId(), spec.name(), spec.domain(),
                    "UNAVAILABLE", null, "The " + spec.domain() + " service is temporarily unavailable (circuit open).", ms(start), null, null));
        } catch (ServiceUnavailableException e) {
            return finish(ctx, round, spec, argsJson, new ToolResult(call.callId(), spec.name(), spec.domain(),
                    "UNAVAILABLE", null, "The " + spec.domain() + " service did not respond in time.", ms(start), null, null));
        } catch (Exception e) {
            log.warn("Tool {} failed: {}", spec.name(), e.toString());
            return finish(ctx, round, spec, argsJson, new ToolResult(call.callId(), spec.name(), spec.domain(),
                    "UNAVAILABLE", null, "The " + spec.domain() + " service could not complete the request.", ms(start), null, null));
        }
    }

    private Object runRead(ToolSpec spec, ToolDefinition tool, ToolContext ctx, JsonNode args) throws Exception {
        CircuitBreaker cb = resilience.breaker(spec.domain());
        Retry retry = resilience.retry(spec.domain());
        Callable<Object> attempt = () -> {
            faults.check(spec.domain());
            return runWithTimeout(tool, ctx, args, timeoutOf(spec));
        };
        return Retry.decorateCallable(retry, CircuitBreaker.decorateCallable(cb, attempt)).call();
    }

    private Object runWithTimeout(ToolDefinition tool, ToolContext ctx, JsonNode args, long timeoutMs) {
        Future<Object> f = executor.submit(() -> tool.execute(ctx, args));
        try {
            return f.get(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            f.cancel(true);
            throw new ServiceUnavailableException("The " + tool.spec().domain() + " service timed out");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ServiceUnavailableException("Interrupted");
        } catch (ExecutionException e) {
            Throwable c = e.getCause();
            if (c instanceof OrchestratorException oe) throw oe;
            throw new ServiceUnavailableException("The " + tool.spec().domain() + " service failed", c);
        }
    }

    private long timeoutOf(ToolSpec spec) {
        return spec.timeoutMs() > 0 ? spec.timeoutMs() : props.getToolTimeoutMs();
    }

    private ToolResult finish(ToolContext ctx, int round, ToolSpec spec, String args, ToolResult r) {
        return finish(ctx, round, spec, args, r, r.toolName());
    }

    private ToolResult finish(ToolContext ctx, int round, ToolSpec spec, String args, ToolResult r, String name) {
        String domain = spec == null ? "unknown" : spec.domain();
        boolean write = spec != null && !spec.readOnly();
        String summary = r.data() == null ? r.status() : r.status() + " " + abbreviate(r.data().toString());
        try {
            tracker.recordStep(ctx.executionId(), round, name, domain, args, r.status(), r.durationMs(), summary, r.error());
            audit.record(ctx.customerId(), ctx.conversationId(), ctx.executionId(), name, domain, write, args,
                    r.status(), r.durationMs(), r.error());
        } catch (RuntimeException e) {
            log.error("Could not record tool step for {}", name, e);
        }
        log.info("tool={} domain={} status={} durationMs={}", name, domain, r.status(), r.durationMs());
        return r;
    }

    private static long ms(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }

    private static String abbreviate(String s) {
        return s.length() > 200 ? s.substring(0, 200) : s;
    }
}