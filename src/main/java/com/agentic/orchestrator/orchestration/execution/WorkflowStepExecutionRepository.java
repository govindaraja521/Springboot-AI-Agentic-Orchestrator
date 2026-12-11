package com.agentic.orchestrator.orchestration.execution;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface WorkflowStepExecutionRepository extends JpaRepository<WorkflowStepExecution, Long> {
    List<WorkflowStepExecution> findByExecutionIdOrderByIdAsc(String executionId);
}