package com.agentic.orchestrator.workflow.account;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BankAccountRepository extends JpaRepository<BankAccount, String> {
    List<BankAccount> findByCustomerIdOrderById(String customerId);
    Optional<BankAccount> findByIdAndCustomerId(String id, String customerId);
}
