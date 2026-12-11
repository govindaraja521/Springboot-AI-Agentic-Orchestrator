package com.agentic.orchestrator.orchestration.execution;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface WorkflowExecutionRepository extends JpaRepository<WorkflowExecution, String> {
    Optional<WorkflowExecution> findByIdAndCustomerId(String id, String customerId);
}