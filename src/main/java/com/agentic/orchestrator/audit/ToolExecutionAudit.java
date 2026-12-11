package com.agentic.orchestrator.audit;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "tool_execution_audit")
@Getter @Setter @NoArgsConstructor
public class ToolExecutionAudit {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String customerId;
    private String conversationId;
    private String executionId;
    private String toolName;
    private String domain;
    private boolean writeOperation;
    private String arguments;
    private String status;
    private Long durationMs;
    private String error;
    private Instant createdAt;
}