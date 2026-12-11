package com.agentic.orchestrator.workflow.transaction;

import java.math.BigDecimal;
import java.time.Instant;

/** Customer-facing view of a transaction. The reference number is masked. */
public record TxnView(String transactionId, Instant date, BigDecimal amount, TxnDirection direction, String channel,
                      String category, String merchant, String description, TxnStatus status, String reference,
                      String accountId, String cardId) {
}
