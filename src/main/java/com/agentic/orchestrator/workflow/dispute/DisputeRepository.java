package com.agentic.orchestrator.workflow.dispute;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface DisputeRepository extends JpaRepository<Dispute, String> {
    Optional<Dispute> findByIdAndCustomerId(String id, String customerId);
    List<Dispute> findByCustomerIdOrderByCreatedAtDesc(String customerId);
    List<Dispute> findByCustomerIdAndTransactionIdAndStatusIn(String customerId, String transactionId, Collection<DisputeStatus> statuses);
}
