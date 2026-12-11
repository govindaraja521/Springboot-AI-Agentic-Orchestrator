package com.agentic.orchestrator.workflow.transaction;

import java.math.BigDecimal;
import java.time.LocalDate;

public record TxnFilter(String accountId, String cardId, LocalDate fromDate, LocalDate toDate,
                        BigDecimal minAmount, BigDecimal maxAmount, TxnStatus status, TxnDirection direction,
                        String channel, String category, String keyword, Integer limit) {
}
