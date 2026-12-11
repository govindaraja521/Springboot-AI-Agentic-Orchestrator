package com.agentic.orchestrator.workflow.payment;

import com.agentic.orchestrator.workflow.transaction.TxnStatus;

import java.math.BigDecimal;
import java.time.Instant;

public final class PaymentDtos {

    private PaymentDtos() {}

    public record PaymentView(String paymentId, String transactionId, String method, PaymentStatus status,
                              String failureCode, String failureReason, ReversalStatus reversalStatus,
                              BigDecimal amount, String merchant, Instant date, String suggestedNextStep) {}

    public record RefundView(String refundId, String transactionId, BigDecimal amount, RefundStatus status,
                             String reason, Instant requestedAt, Instant completedAt) {}

    /** One failed/affected transaction with its payment, reversal and refund state, already correlated. */
    public record RefundStatusView(String transactionId, BigDecimal amount, TxnStatus transactionStatus,
                                   PaymentStatus paymentStatus, ReversalStatus reversalStatus, RefundView refund,
                                   String outcome, boolean needsAttention) {}
}
