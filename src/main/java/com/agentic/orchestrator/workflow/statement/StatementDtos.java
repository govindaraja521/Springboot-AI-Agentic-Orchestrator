package com.agentic.orchestrator.workflow.statement;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class StatementDtos {

    private StatementDtos() {}

    public record StatementView(String statementId, StatementType type, String accountId, String cardId,
                                LocalDate periodStart, LocalDate periodEnd, BigDecimal openingBalance,
                                BigDecimal closingBalance, BigDecimal totalDebits, BigDecimal totalCredits,
                                String downloadUrl) {}

    public record RecurringPayment(String merchant, BigDecimal amount, int months) {}

    public record StatementSummary(StatementView statement, int transactionCount, BigDecimal totalDebits,
                                   BigDecimal totalCredits, Map<String, BigDecimal> spendByCategory,
                                   List<Map<String, Object>> topMerchants, List<RecurringPayment> recurringPayments) {}
}
