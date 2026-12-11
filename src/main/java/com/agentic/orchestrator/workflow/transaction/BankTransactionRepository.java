package com.agentic.orchestrator.workflow.transaction;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface BankTransactionRepository extends JpaRepository<BankTransaction, String>,
        JpaSpecificationExecutor<BankTransaction> {
    Optional<BankTransaction> findByIdAndCustomerId(String id, String customerId);
    List<BankTransaction> findByCustomerIdAndIdIn(String customerId, Collection<String> ids);
}
