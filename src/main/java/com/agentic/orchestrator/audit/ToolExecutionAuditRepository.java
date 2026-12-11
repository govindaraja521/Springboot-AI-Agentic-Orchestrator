package com.agentic.orchestrator.audit;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ToolExecutionAuditRepository extends JpaRepository<ToolExecutionAudit, Long> {
    List<ToolExecutionAudit> findByCustomerIdOrderByCreatedAtDesc(String customerId, Pageable page);
}