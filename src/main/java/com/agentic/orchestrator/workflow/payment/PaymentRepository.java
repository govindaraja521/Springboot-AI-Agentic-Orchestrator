package com.agentic.orchestrator.workflow.payment;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PaymentRepository extends JpaRepository<Payment, String> {
    Optional<Payment> findByIdAndCustomerId(String id, String customerId);
    Optional<Payment> findByTransactionIdAndCustomerId(String transactionId, String customerId);
    List<Payment> findByCustomerIdAndTransactionIdIn(String customerId, Collection<String> transactionIds);
    List<Payment> findByCustomerIdAndStatusAndCreatedAtAfterOrderByCreatedAtDesc(String customerId, PaymentStatus status,
                                                                               Instant after, Pageable page);
}
