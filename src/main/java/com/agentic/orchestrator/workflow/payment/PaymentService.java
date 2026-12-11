package com.agentic.orchestrator.workflow.payment;

import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.common.state.KeyValueStore;
import com.agentic.orchestrator.config.BankFlowProperties;
import com.agentic.orchestrator.workflow.payment.PaymentDtos.*;
import com.agentic.orchestrator.workflow.transaction.TransactionLookup;
import com.agentic.orchestrator.workflow.transaction.TxnDirection;
import com.agentic.orchestrator.workflow.transaction.TxnStatus;
import com.agentic.orchestrator.workflow.transaction.TxnView;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Payment and Refund workflow. Owns payments and refunds. Reads transactions only through TransactionLookup. */
@Service
public class PaymentService {

    private static final List<RefundStatus> ACTIVE = List.of(RefundStatus.REQUESTED, RefundStatus.APPROVED, RefundStatus.COMPLETED);

    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final TransactionLookup transactions;
    private final KeyValueStore store;
    private final BankFlowProperties props;

    public PaymentService(PaymentRepository payments, RefundRepository refunds, TransactionLookup transactions,
                          KeyValueStore store, BankFlowProperties props) {
        this.payments = payments;
        this.refunds = refunds;
        this.transactions = transactions;
        this.store = store;
        this.props = props;
    }

    @Transactional(readOnly = true)
    public List<PaymentView> failedPayments(String customerId, Integer days, Integer limit) {
        int d = days == null ? 90 : Math.max(1, Math.min(days, 365));
        int l = limit == null ? 20 : Math.max(1, Math.min(limit, 100));
        List<Payment> list = payments.findByCustomerIdAndStatusAndCreatedAtAfterOrderByCreatedAtDesc(
                customerId, PaymentStatus.FAILED, Instant.now().minus(d, ChronoUnit.DAYS), PageRequest.of(0, l));
        return toViews(customerId, list);
    }

    @Transactional(readOnly = true)
    public PaymentView payment(String customerId, String paymentId, String transactionId) {
        Payment p;
        if (paymentId != null) {
            p = payments.findByIdAndCustomerId(paymentId, customerId).orElseThrow(() -> DomainException.notFound("Payment " + paymentId));
        } else if (transactionId != null) {
            p = payments.findByTransactionIdAndCustomerId(transactionId, customerId)
                    .orElseThrow(() -> DomainException.notFound("Payment for transaction " + transactionId));
        } else {
            throw new DomainException("Provide a payment ID or a transaction ID.");
        }
        return toViews(customerId, List.of(p)).get(0);
    }

    /** For each transaction: payment status, reversal and refund state, with a plain outcome label. */
    @Transactional(readOnly = true)
    public List<RefundStatusView> refundStatus(String customerId, List<String> transactionIds) {
        if (transactionIds == null || transactionIds.isEmpty()) return List.of();
        Map<String, TxnView> txns = transactions.findOwned(customerId, transactionIds).stream()
                .collect(Collectors.toMap(TxnView::transactionId, Function.identity()));
        Map<String, Payment> pays = payments.findByCustomerIdAndTransactionIdIn(customerId, txns.keySet()).stream()
                .collect(Collectors.toMap(Payment::getTransactionId, Function.identity(), (a, b) -> a));
        Map<String, List<Refund>> refs = refunds.findByCustomerIdAndTransactionIdIn(customerId, txns.keySet()).stream()
                .collect(Collectors.groupingBy(Refund::getTransactionId));

        List<RefundStatusView> out = new ArrayList<>();
        for (String id : transactionIds) {
            TxnView t = txns.get(id);
            if (t == null) continue;
            Payment p = pays.get(id);
            Refund r = refs.getOrDefault(id, List.of()).stream().max(Comparator.comparing(Refund::getRequestedAt)).orElse(null);
            ReversalStatus rev = p == null ? ReversalStatus.NONE : p.getReversalStatus();
            String outcome = outcome(t, rev, r);
            boolean attention = outcome.equals("NOT_REFUNDED") || outcome.equals("REVERSAL_PENDING") || outcome.equals("REFUND_REJECTED");
            out.add(new RefundStatusView(id, t.amount(), t.status(), p == null ? null : p.getStatus(), rev,
                    r == null ? null : view(r), outcome, attention));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<RefundView> refunds(String customerId, RefundStatus status) {
        List<Refund> list = status == null ? refunds.findByCustomerIdOrderByRequestedAtDesc(customerId)
                : refunds.findByCustomerIdAndStatusOrderByRequestedAtDesc(customerId, status);
        return list.stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public RefundView refund(String customerId, String refundId) {
        return refunds.findByIdAndCustomerId(refundId, customerId).map(this::view)
                .orElseThrow(() -> DomainException.notFound("Refund " + refundId));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewRefund(String customerId, String transactionId, String reason) {
        TxnView t = checkEligible(customerId, transactionId);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("action", "Request refund");
        m.put("transactionId", t.transactionId());
        m.put("merchant", t.merchant());
        m.put("amount", t.amount());
        m.put("transactionStatus", t.status());
        m.put("reason", reason == null || reason.isBlank() ? "Failed transaction, amount not reversed" : reason.trim());
        m.put("effect", "A refund request is raised with the bank. It is reviewed before any amount is credited.");
        return m;
    }

    /** Idempotent: asking again for a transaction with an active refund returns the existing request. */
    @Transactional
    public Map<String, Object> createRefund(String customerId, String transactionId, String reason) {
        String baseKey = "refund:" + customerId + ":" + transactionId;
        Optional<String> cached = store.get("idem:" + baseKey);
        if (cached.isPresent()) {
            Optional<Refund> existing = refunds.findByIdAndCustomerId(cached.get(), customerId).filter(r -> ACTIVE.contains(r.getStatus()));
            if (existing.isPresent()) return Map.of("refund", view(existing.get()), "duplicate", true);
        }
        Optional<Refund> active = refunds.findByCustomerIdAndTransactionIdIn(customerId, List.of(transactionId)).stream()
                .filter(r -> ACTIVE.contains(r.getStatus())).findFirst();
        if (active.isPresent()) return Map.of("refund", view(active.get()), "duplicate", true);

        TxnView t = checkEligible(customerId, transactionId);
        Refund r = new Refund();
        r.setId("RFD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        r.setTransactionId(transactionId);
        r.setCustomerId(customerId);
        r.setAmount(t.amount());
        r.setStatus(RefundStatus.REQUESTED);
        r.setReason(reason == null || reason.isBlank() ? "Failed transaction, amount not reversed" : reason.trim());
        r.setIdempotencyKey(baseKey + ":" + (refunds.countByCustomerIdAndTransactionId(customerId, transactionId) + 1));
        r.setRequestedAt(Instant.now());
        refunds.save(r);
        store.put("idem:" + baseKey, r.getId(), Duration.ofSeconds(props.getIdempotencyTtlSeconds()));
        return Map.of("refund", view(r), "duplicate", false);
    }

    /** Bank-side simulation: moves a refund through its lifecycle. */
    @Transactional
    public RefundView updateRefundStatus(String refundId, RefundStatus status) {
        Refund r = refunds.findById(refundId).orElseThrow(() -> DomainException.notFound("Refund " + refundId));
        r.setStatus(status);
        if (status == RefundStatus.COMPLETED) {
            r.setCompletedAt(Instant.now());
            payments.findByTransactionIdAndCustomerId(r.getTransactionId(), r.getCustomerId()).ifPresent(p -> {
                p.setReversalStatus(ReversalStatus.REVERSED);
                payments.save(p);
            });
        }
        return view(refunds.save(r));
    }

    private TxnView checkEligible(String customerId, String transactionId) {
        TxnView t = transactions.findOwned(customerId, transactionId)
                .orElseThrow(() -> DomainException.notFound("Transaction " + transactionId));
        if (t.status() != TxnStatus.FAILED || t.direction() != TxnDirection.DEBIT) {
            throw DomainException.conflict("Transaction " + transactionId + " is " + t.status()
                    + ". Only failed debit transactions are eligible for a refund request.");
        }
        Payment p = payments.findByTransactionIdAndCustomerId(transactionId, customerId).orElse(null);
        if (p != null && p.getReversalStatus() == ReversalStatus.REVERSED) {
            throw DomainException.conflict("The amount of transaction " + transactionId + " was already reversed to the account.");
        }
        boolean active = refunds.findByCustomerIdAndTransactionIdIn(customerId, List.of(transactionId)).stream()
                .anyMatch(r -> ACTIVE.contains(r.getStatus()));
        if (active) throw DomainException.conflict("A refund already exists for transaction " + transactionId + ".");
        return t;
    }

    private static String outcome(TxnView t, ReversalStatus rev, Refund r) {
        if (r != null) {
            switch (r.getStatus()) {
                case COMPLETED: return "REFUNDED";
                case REQUESTED:
                case APPROVED: return "REFUND_IN_PROGRESS";
                case REJECTED: break;
            }
        }
        if (rev == ReversalStatus.REVERSED) return "AUTO_REVERSED";
        if (rev == ReversalStatus.PENDING_REVERSAL) return "REVERSAL_PENDING";
        if (r != null) return "REFUND_REJECTED";
        return t.status() == TxnStatus.FAILED ? "NOT_REFUNDED" : "NOT_APPLICABLE";
    }

    private List<PaymentView> toViews(String customerId, List<Payment> list) {
        Map<String, TxnView> txns = transactions.findOwned(customerId, list.stream().map(Payment::getTransactionId).toList()).stream()
                .collect(Collectors.toMap(TxnView::transactionId, Function.identity()));
        return list.stream().map(p -> {
            TxnView t = txns.get(p.getTransactionId());
            return new PaymentView(p.getId(), p.getTransactionId(), p.getMethod(), p.getStatus(), p.getFailureCode(),
                    p.getFailureReason(), p.getReversalStatus(), t == null ? null : t.amount(),
                    t == null ? null : t.merchant(), p.getCreatedAt(), nextStep(p));
        }).toList();
    }

    private static String nextStep(Payment p) {
        if (p.getStatus() != PaymentStatus.FAILED) return null;
        if (p.getReversalStatus() == ReversalStatus.REVERSED) return "The amount was already returned to your account. You can retry the payment.";
        if (p.getReversalStatus() == ReversalStatus.PENDING_REVERSAL) return "A reversal is in progress. If the amount is not credited within 5 working days, request a refund.";
        return "If the amount was debited, request a refund for this transaction.";
    }

    private RefundView view(Refund r) {
        return new RefundView(r.getId(), r.getTransactionId(), r.getAmount(), r.getStatus(), r.getReason(),
                r.getRequestedAt(), r.getCompletedAt());
    }
}
