package com.agentic.orchestrator.workflow;

import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.workflow.account.AccountService;
import com.agentic.orchestrator.workflow.card.CardService;
import com.agentic.orchestrator.workflow.dispute.DisputeService;
import com.agentic.orchestrator.workflow.payment.PaymentDtos.RefundStatusView;
import com.agentic.orchestrator.workflow.payment.PaymentService;
import com.agentic.orchestrator.workflow.profile.AddressType;
import com.agentic.orchestrator.workflow.profile.ProfileDtos.AddressUpdate;
import com.agentic.orchestrator.workflow.profile.ProfileService;
import com.agentic.orchestrator.workflow.statement.StatementDtos.StatementSummary;
import com.agentic.orchestrator.workflow.statement.StatementService;
import com.agentic.orchestrator.workflow.statement.StatementType;
import com.agentic.orchestrator.workflow.transaction.TransactionService;
import com.agentic.orchestrator.workflow.transaction.TxnFilter;
import com.agentic.orchestrator.workflow.transaction.TxnStatus;
import com.agentic.orchestrator.workflow.transaction.TxnView;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class DomainWorkflowTest {

    @Autowired AccountService accounts;
    @Autowired CardService cards;
    @Autowired TransactionService transactions;
    @Autowired PaymentService payments;
    @Autowired StatementService statements;
    @Autowired DisputeService disputes;
    @Autowired ProfileService profile;

    @Test
    void seedDataMeetsTheSpecifiedVolumes() {
        assertEquals(10, profile.all().size());
        assertTrue(accounts.list("C001").size() >= 2);
        assertTrue(cards.list("C002").size() >= 2);
        for (TxnStatus s : TxnStatus.values()) {
            assertFalse(transactions.search("C001", new TxnFilter(null, null, null, null, null, null, s, null, null, null, null, 100)).isEmpty(),
                    "C001 should have " + s + " transactions");
        }
    }

    @Test
    void accountNumbersAreMasked() {
        accounts.list("C001").forEach(a -> assertTrue(a.accountNumber().matches("XXXXXX\\d{4}"), a.accountNumber()));
        cards.list("C001").forEach(c -> assertTrue(c.cardNumber().matches("XXXX XXXX XXXX \\d{4}"), c.cardNumber()));
    }

    @Test
    void customersCannotSeeEachOthersData() {
        String foreignAccount = accounts.list("C002").get(0).accountId();
        assertThrows(DomainException.class, () -> accounts.balance("C001", foreignAccount));
        String foreignCard = cards.list("C002").get(0).cardId();
        assertThrows(DomainException.class, () -> cards.summary("C001", foreignCard));
        String foreignTxn = transactions.search("C002", new TxnFilter(null, null, null, null, null, null, null, null, null, null, null, 1)).get(0).transactionId();
        assertThrows(DomainException.class, () -> transactions.details("C001", foreignTxn));
        assertTrue(transactions.search("C001", new TxnFilter(null, null, null, null, null, null, null, null, null, null, null, 100))
                .stream().noneMatch(t -> t.transactionId().equals(foreignTxn)));
    }

    @Test
    void transactionFiltersApplyAmountStatusAndChannel() {
        List<TxnView> big = transactions.search("C001", new TxnFilter(null, null, null, null, new BigDecimal("10000"), null, null, null, null, null, null, 100));
        assertTrue(big.stream().allMatch(t -> t.amount().compareTo(new BigDecimal("10000")) >= 0));
        List<TxnView> failed = transactions.failed("C001", 30, null, null, 50);
        assertFalse(failed.isEmpty());
        assertTrue(failed.stream().allMatch(t -> t.status() == TxnStatus.FAILED));
        assertTrue(failed.stream().allMatch(t -> t.reference().startsWith("XXXX")));
    }

    @Test
    void detectsTheSeededDuplicateCharge() {
        List<Map<String, Object>> dup = transactions.duplicates("C001", 30);
        assertTrue(dup.stream().anyMatch(d -> "Swiggy".equals(d.get("merchant"))));
    }

    @Test
    void spendingAnalysisIsComputedFromRecords() {
        Map<String, Object> a = transactions.analyzeSpending("C001", 3, null, null);
        BigDecimal total = (BigDecimal) a.get("totalSpend");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> monthly = (List<Map<String, Object>>) a.get("monthly");
        assertEquals(3, monthly.size());
        BigDecimal sum = monthly.stream().map(m -> (BigDecimal) m.get("totalSpend")).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, total.compareTo(sum));
        assertTrue(total.signum() > 0);
    }

    @Test
    void failedTransactionsAreCorrelatedWithRefundState() {
        List<String> ids = transactions.failed("C001", null, null, null, 50).stream().map(TxnView::transactionId).toList();
        List<RefundStatusView> status = payments.refundStatus("C001", ids);
        assertEquals(ids.size(), status.size());
        assertTrue(status.stream().anyMatch(RefundStatusView::needsAttention), "C001 has a failed transaction without a refund");
        assertTrue(status.stream().allMatch(s -> s.outcome() != null));
    }

    @Test
    void refundRequestIsIdempotentAndChecksEligibility() {
        List<String> ids = transactions.failed("C004", null, null, null, 50).stream().map(TxnView::transactionId).toList();
        String target = payments.refundStatus("C004", ids).stream()
                .filter(s -> s.outcome().equals("NOT_REFUNDED")).findFirst().orElseThrow().transactionId();

        Map<String, Object> first = payments.createRefund("C004", target, "Amount not credited");
        Map<String, Object> second = payments.createRefund("C004", target, "Amount not credited");
        assertEquals(false, first.get("duplicate"));
        assertEquals(true, second.get("duplicate"));
        assertEquals(((com.agentic.orchestrator.workflow.payment.PaymentDtos.RefundView) first.get("refund")).refundId(),
                ((com.agentic.orchestrator.workflow.payment.PaymentDtos.RefundView) second.get("refund")).refundId());
        assertEquals("REFUND_IN_PROGRESS", payments.refundStatus("C004", List.of(target)).get(0).outcome());

        String successTxn = transactions.search("C004", new TxnFilter(null, null, null, null, null, null, TxnStatus.SUCCESS, null, null, null, null, 1)).get(0).transactionId();
        assertThrows(DomainException.class, () -> payments.createRefund("C004", successTxn, null));
    }

    @Test
    void refundForAnotherCustomersTransactionIsRejected() {
        String foreign = transactions.failed("C002", null, null, null, 5).get(0).transactionId();
        assertThrows(DomainException.class, () -> payments.createRefund("C001", foreign, null));
    }

    @Test
    void cardBlockingValidatesState() {
        String blocked = cards.list("C006").stream().filter(c -> c.status().name().equals("BLOCKED")).findFirst().orElseThrow().cardId();
        assertThrows(DomainException.class, () -> cards.previewBlock("C006", blocked));
        assertEquals("CARD-2001", cards.resolveCardId("C001", null, "1234"));
        assertThrows(DomainException.class, () -> cards.resolveCardId("C002", null, "1234"));
    }

    @Test
    void addressUpdateValidatesAndRecordsHistory() {
        assertThrows(DomainException.class, () -> profile.updateAddress("C005",
                new AddressUpdate(AddressType.RESIDENTIAL, "12 MG Road", null, "Hyderabad", "Telangana", "5000", null)));
        profile.updateAddress("C005", new AddressUpdate(AddressType.RESIDENTIAL, "12 MG Road", null, "Hyderabad", "Telangana", "500001", null));
        assertTrue(profile.getAddresses("C005").stream().anyMatch(a -> a.addressType().equals("RESIDENTIAL") && a.city().equals("Hyderabad")));
        assertFalse(profile.recentChanges("C005").isEmpty());
    }

    @Test
    void statementsSummarizeAndRenderPdf() {
        var latest = statements.list("C001", StatementType.CARD, null, null, null, null, true);
        assertFalse(latest.isEmpty());
        String id = latest.get(0).statementId();
        StatementSummary summary = statements.summary("C001", id);
        assertEquals(0, summary.totalDebits().compareTo(latest.get(0).totalDebits()));
        byte[] pdf = statements.pdf("C001", id);
        assertEquals("%PDF", new String(pdf, 0, 4));
        assertThrows(DomainException.class, () -> statements.summary("C002", id));
    }

    @Test
    void disputesRejectDuplicatesAndUnknownReasons() {
        TxnView t = transactions.search("C008", new TxnFilter(null, null, null, null, null, null, TxnStatus.SUCCESS, null, null, null, null, 1)).get(0);
        assertThrows(DomainException.class, () -> disputes.create("C008", t.transactionId(), "BOGUS", "x"));
        var d = disputes.create("C008", t.transactionId(), "UNAUTHORIZED", "Not mine");
        assertEquals("OPEN", d.status().name());
        assertThrows(DomainException.class, () -> disputes.create("C008", t.transactionId(), "UNAUTHORIZED", "again"));
        var withDoc = disputes.addDocument("C008", d.disputeId(), "receipt.pdf", "Receipt attached");
        assertEquals(1, withDoc.documents().size());
        assertThrows(DomainException.class, () -> disputes.details("C001", d.disputeId()));
    }
}