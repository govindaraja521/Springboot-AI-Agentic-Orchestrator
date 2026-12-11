package com.agentic.orchestrator.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;

/** Records who called which API, with what arguments, and how it ended. */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger("bankflow.audit");

    private final ToolExecutionAuditRepository repo;

    public AuditService(ToolExecutionAuditRepository repo) {
        this.repo = repo;
    }

    public void record(String customerId, String conversationId, String executionId, String tool, String domain,
                       boolean write, String arguments, String status, long durationMs, String error) {
        ToolExecutionAudit a = new ToolExecutionAudit();
        a.setCustomerId(customerId);
        a.setConversationId(conversationId);
        a.setExecutionId(executionId);
        a.setToolName(tool);
        a.setDomain(domain);
        a.setWriteOperation(write);
        a.setArguments(arguments == null ? null : arguments.length() > 4000 ? arguments.substring(0, 4000) : arguments);
        a.setStatus(status);
        a.setDurationMs(durationMs);
        a.setError(error == null ? null : error.length() > 500 ? error.substring(0, 500) : error);
        a.setCreatedAt(Instant.now());
        repo.save(a);
        log.info("audit customer={} execution={} tool={} domain={} write={} status={} durationMs={}",
                customerId, executionId, tool, domain, write, status, durationMs);
    }
}