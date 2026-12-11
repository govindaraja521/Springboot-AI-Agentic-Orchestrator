package com.agentic.orchestrator.orchestration.execution;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "workflow_step_executions")
@Getter @Setter @NoArgsConstructor
public class WorkflowStepExecution {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String executionId;
    private int roundNo;
    private String toolName;
    private String domain;
    private String arguments;
    private String status;
    private Long durationMs;
    private String resultSummary;
    private String error;
    private Instant startedAt;
}