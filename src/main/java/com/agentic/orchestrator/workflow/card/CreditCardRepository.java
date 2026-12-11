package com.agentic.orchestrator.workflow.card;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CreditCardRepository extends JpaRepository<CreditCard, String> {
    List<CreditCard> findByCustomerIdOrderById(String customerId);
    Optional<CreditCard> findByIdAndCustomerId(String id, String customerId);
    List<CreditCard> findByCustomerIdAndCardLast4(String customerId, String last4);
}
