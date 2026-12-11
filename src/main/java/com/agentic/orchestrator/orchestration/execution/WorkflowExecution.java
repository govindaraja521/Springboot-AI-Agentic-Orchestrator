package com.agentic.orchestrator.orchestration.execution;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "workflow_executions")
@Getter @Setter @NoArgsConstructor
public class WorkflowExecution {

    @Id
    private String id;
    private String conversationId;
    private String customerId;
    private String userMessage;
    @Enumerated(EnumType.STRING)
    private ExecutionStatus status;
    private String intents;
    private int promptTokens;
    private int completionTokens;
    private Instant startedAt;
    private Instant completedAt;
    private String error;
}