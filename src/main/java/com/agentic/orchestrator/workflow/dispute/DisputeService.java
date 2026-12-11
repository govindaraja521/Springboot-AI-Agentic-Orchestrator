package com.agentic.orchestrator.workflow.dispute;

import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.workflow.dispute.DisputeDtos.*;
import com.agentic.orchestrator.workflow.transaction.TransactionLookup;
import com.agentic.orchestrator.workflow.transaction.TxnStatus;
import com.agentic.orchestrator.workflow.transaction.TxnView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.*;

/** Dispute Management workflow. Owns disputes and their supporting documents. */
@Service
public class DisputeService {

    public static final Set<String> REASONS = Set.of("UNAUTHORIZED", "DUPLICATE_CHARGE", "INCORRECT_AMOUNT",
            "SERVICE_NOT_RECEIVED", "AMOUNT_DEBITED_BUT_FAILED", "OTHER");
    private static final List<DisputeStatus> OPEN = List.of(DisputeStatus.OPEN, DisputeStatus.UNDER_REVIEW);

    private final DisputeRepository disputes;
    private final DisputeDocumentRepository documents;
    private final TransactionLookup transactions;

    public DisputeService(DisputeRepository disputes, DisputeDocumentRepository documents, TransactionLookup transactions) {
        this.disputes = disputes;
        this.documents = documents;
        this.transactions = transactions;
    }

    @Transactional(readOnly = true)
    public List<DisputeView> list(String customerId) {
        List<Dispute> list = disputes.findByCustomerIdOrderByCreatedAtDesc(customerId);
        Map<String, TxnView> txns = new HashMap<>();
        transactions.findOwned(customerId, list.stream().map(Dispute::getTransactionId).toList())
                .forEach(t -> txns.put(t.transactionId(), t));
        return list.stream().map(d -> view(d, txns.get(d.getTransactionId()), List.of())).toList();
    }

    @Transactional(readOnly = true)
    public DisputeView details(String customerId, String disputeId) {
        Dispute d = owned(customerId, disputeId);
        TxnView t = transactions.findOwned(customerId, d.getTransactionId()).orElse(null);
        return view(d, t, docs(d.getId()));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewCreate(String customerId, String transactionId, String reasonCode, String description) {
        TxnView t = checkCreate(customerId, transactionId, reasonCode);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("action", "Raise a dispute");
        m.put("transactionId", transactionId);
        m.put("merchant", t.merchant());
        m.put("amount", t.amount());
        m.put("reason", reasonCode);
        m.put("description", description == null ? "" : description);
        m.put("effect", "The bank investigates and updates the dispute status. You can add supporting information later.");
        return m;
    }

    @Transactional
    public DisputeView create(String customerId, String transactionId, String reasonCode, String description) {
        TxnView t = checkCreate(customerId, transactionId, reasonCode);
        Dispute d = new Dispute();
        d.setId("DSP-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        d.setCustomerId(customerId);
        d.setTransactionId(transactionId);
        d.setReasonCode(reasonCode);
        d.setDescription(description);
        d.setStatus(DisputeStatus.OPEN);
        d.setCreatedAt(Instant.now());
        d.setUpdatedAt(d.getCreatedAt());
        disputes.save(d);
        return view(d, t, List.of());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewDocument(String customerId, String disputeId, String fileName, String note) {
        Dispute d = owned(customerId, disputeId);
        checkOpen(d);
        if (blank(fileName) && blank(note)) throw new DomainException("Provide a note or a file name to add.");
        return Map.of("action", "Add supporting information", "disputeId", d.getId(),
                "fileName", fileName == null ? "" : fileName, "note", note == null ? "" : note);
    }

    @Transactional
    public DisputeView addDocument(String customerId, String disputeId, String fileName, String note) {
        Dispute d = owned(customerId, disputeId);
        checkOpen(d);
        if (blank(fileName) && blank(note)) throw new DomainException("Provide a note or a file name to add.");
        DisputeDocument doc = new DisputeDocument();
        doc.setId("DOC-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        doc.setDisputeId(d.getId());
        doc.setFileName(fileName);
        doc.setNote(note);
        doc.setAddedAt(Instant.now());
        documents.save(doc);
        d.setUpdatedAt(Instant.now());
        disputes.save(d);
        return view(d, transactions.findOwned(customerId, d.getTransactionId()).orElse(null), docs(d.getId()));
    }

    /** Bank-side simulation: sets the dispute status and resolution. */
    @Transactional
    public DisputeView updateStatus(String disputeId, DisputeStatus status, String resolution) {
        Dispute d = disputes.findById(disputeId).orElseThrow(() -> DomainException.notFound("Dispute " + disputeId));
        d.setStatus(status);
        d.setResolution(resolution);
        d.setUpdatedAt(Instant.now());
        disputes.save(d);
        return view(d, transactions.findOwned(d.getCustomerId(), d.getTransactionId()).orElse(null), docs(d.getId()));
    }

    private TxnView checkCreate(String customerId, String transactionId, String reasonCode) {
        TxnView t = transactions.findOwned(customerId, transactionId)
                .orElseThrow(() -> DomainException.notFound("Transaction " + transactionId));
        if (reasonCode == null || !REASONS.contains(reasonCode)) {
            throw new DomainException("Reason must be one of " + new TreeSet<>(REASONS) + ".");
        }
        if (t.status() == TxnStatus.REVERSED) throw DomainException.conflict("Transaction " + transactionId + " was already reversed.");
        if (!disputes.findByCustomerIdAndTransactionIdAndStatusIn(customerId, transactionId, OPEN).isEmpty()) {
            throw DomainException.conflict("There is already an open dispute for transaction " + transactionId + ".");
        }
        return t;
    }

    private static void checkOpen(Dispute d) {
        if (!OPEN.contains(d.getStatus())) {
            throw DomainException.conflict("Dispute " + d.getId() + " is " + d.getStatus() + " and cannot take more information.");
        }
    }

    private Dispute owned(String customerId, String disputeId) {
        return disputes.findByIdAndCustomerId(disputeId, customerId).orElseThrow(() -> DomainException.notFound("Dispute " + disputeId));
    }

    private List<DocumentView> docs(String disputeId) {
        return documents.findByDisputeIdOrderByAddedAt(disputeId).stream()
                .map(x -> new DocumentView(x.getId(), x.getFileName(), x.getNote(), x.getAddedAt())).toList();
    }

    private DisputeView view(Dispute d, TxnView t, List<DocumentView> docs) {
        return new DisputeView(d.getId(), d.getTransactionId(), t == null ? null : t.merchant(), t == null ? null : t.amount(),
                d.getReasonCode(), d.getDescription(), d.getStatus(), d.getResolution(), d.getCreatedAt(), d.getUpdatedAt(), docs);
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
