package com.agentic.orchestrator.workflow.transaction;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * The only way other workflows read transactions. It plays the role of a service client:
 * other modules never touch the transaction tables or repository directly.
 */
public interface TransactionLookup {

    Optional<TxnView> findOwned(String customerId, String transactionId);

    List<TxnView> findOwned(String customerId, List<String> transactionIds);

    /** Transactions of an account or card (one of them may be null) in [from, to). */
    List<TxnView> findInPeriod(String customerId, String accountId, String cardId, Instant from, Instant to);
}
