package com.agentic.orchestrator.workflow.payment;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface RefundRepository extends JpaRepository<Refund, String> {
    Optional<Refund> findByIdAndCustomerId(String id, String customerId);
    Optional<Refund> findByIdempotencyKey(String key);
    List<Refund> findByCustomerIdOrderByRequestedAtDesc(String customerId);
    List<Refund> findByCustomerIdAndStatusOrderByRequestedAtDesc(String customerId, RefundStatus status);
    List<Refund> findByCustomerIdAndTransactionIdIn(String customerId, Collection<String> transactionIds);
    long countByCustomerIdAndTransactionId(String customerId, String transactionId);
}
