package com.agentic.orchestrator.workflow.statement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AccountStatementRepository extends JpaRepository<AccountStatement, String> {

    Optional<AccountStatement> findByIdAndCustomerId(String id, String customerId);

    @Query("""
            select s from AccountStatement s
            where s.customerId = :customerId
              and (:type is null or s.statementType = :type)
              and (:accountId is null or s.accountId = :accountId)
              and (:cardId is null or s.cardId = :cardId)
              and s.periodEnd >= :from and s.periodStart <= :to
            order by s.periodEnd desc, s.id
            """)
    List<AccountStatement> find(String customerId, StatementType type, String accountId, String cardId,
                                LocalDate from, LocalDate to);
}
