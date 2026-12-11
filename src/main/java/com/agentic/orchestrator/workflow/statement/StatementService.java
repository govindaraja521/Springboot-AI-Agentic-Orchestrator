package com.agentic.orchestrator.workflow.statement;

import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.workflow.statement.StatementDtos.*;
import com.agentic.orchestrator.workflow.transaction.*;
import com.lowagie.text.Document;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/** Statement Management workflow. Owns statements. Reads transactions only through TransactionLookup. */
@Service
@Transactional(readOnly = true)
public class StatementService {

    private final AccountStatementRepository statements;
    private final TransactionLookup transactions;

    public StatementService(AccountStatementRepository statements, TransactionLookup transactions) {
        this.statements = statements;
        this.transactions = transactions;
    }

    /** With latestOnly, returns the newest statement of each account or card that matches. */
    public List<StatementView> list(String customerId, StatementType type, String accountId, String cardId,
                                    LocalDate from, LocalDate to, boolean latestOnly) {
        LocalDate f = from == null ? LocalDate.of(2000, 1, 1) : from;
        LocalDate t = to == null ? LocalDate.of(2999, 1, 1) : to;
        List<AccountStatement> list = statements.find(customerId, type, accountId, cardId, f, t);
        if (latestOnly) {
            Map<String, AccountStatement> latest = new LinkedHashMap<>();
            for (AccountStatement s : list) latest.putIfAbsent(s.getAccountId() != null ? s.getAccountId() : s.getCardId(), s);
            list = new ArrayList<>(latest.values());
        }
        return list.stream().map(this::view).toList();
    }

    public StatementSummary summary(String customerId, String statementId) {
        AccountStatement s = owned(customerId, statementId);
        List<TxnView> txns = periodTxns(s).stream().filter(t -> t.status() == TxnStatus.SUCCESS).toList();
        BigDecimal debits = sum(txns, TxnDirection.DEBIT);
        BigDecimal credits = sum(txns, TxnDirection.CREDIT);

        Map<String, BigDecimal> byCat = new TreeMap<>();
        Map<String, BigDecimal> byMerchant = new HashMap<>();
        for (TxnView t : txns) {
            if (t.direction() != TxnDirection.DEBIT) continue;
            byCat.merge(t.category(), t.amount(), BigDecimal::add);
            byMerchant.merge(t.merchant(), t.amount(), BigDecimal::add);
        }
        List<Map<String, Object>> top = byMerchant.entrySet().stream()
                .sorted(Map.Entry.<String, BigDecimal>comparingByValue().reversed()).limit(5)
                .map(e -> Map.<String, Object>of("merchant", e.getKey(), "total", e.getValue())).toList();
        return new StatementSummary(view(s), txns.size(), debits, credits, byCat, top, recurring(s));
    }

    public byte[] pdf(String customerId, String statementId) {
        AccountStatement s = owned(customerId, statementId);
        List<TxnView> txns = periodTxns(s);
        DateTimeFormatter df = DateTimeFormatter.ofPattern("dd MMM yyyy").withZone(ZoneOffset.UTC);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 36, 36, 36, 36);
        PdfWriter.getInstance(doc, out);
        doc.open();
        doc.add(new Paragraph("BankFlow AI - " + (s.getStatementType() == StatementType.CARD ? "Credit Card" : "Account") + " Statement",
                FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16)));
        doc.add(new Paragraph("Synthetic demo data. Not a real bank statement.", FontFactory.getFont(FontFactory.HELVETICA_OBLIQUE, 8)));
        doc.add(new Paragraph(" "));
        doc.add(new Paragraph("Statement: " + s.getId() + "   Customer: " + s.getCustomerId()));
        doc.add(new Paragraph("Source: " + (s.getAccountId() != null ? s.getAccountId() : s.getCardId())));
        doc.add(new Paragraph("Period: " + s.getPeriodStart() + " to " + s.getPeriodEnd()));
        doc.add(new Paragraph("Opening balance: " + s.getOpeningBalance() + "   Closing balance: " + s.getClosingBalance()));
        doc.add(new Paragraph("Total debits: " + s.getTotalDebits() + "   Total credits: " + s.getTotalCredits()));
        doc.add(new Paragraph(" "));
        PdfPTable table = new PdfPTable(new float[]{2, 4, 2, 2, 2});
        table.setWidthPercentage(100);
        for (String h : List.of("Date", "Merchant", "Category", "Status", "Amount")) {
            PdfPCell c = new PdfPCell(new Phrase(h, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9)));
            table.addCell(c);
        }
        for (TxnView t : txns) {
            table.addCell(cell(df.format(t.date())));
            table.addCell(cell(t.merchant()));
            table.addCell(cell(t.category()));
            table.addCell(cell(t.status().name()));
            table.addCell(cell((t.direction() == TxnDirection.DEBIT ? "-" : "+") + t.amount()));
        }
        doc.add(table);
        doc.close();
        return out.toByteArray();
    }

    private static PdfPCell cell(String text) {
        return new PdfPCell(new Phrase(text, FontFactory.getFont(FontFactory.HELVETICA, 9)));
    }

    private List<RecurringPayment> recurring(AccountStatement s) {
        LocalDate from = s.getPeriodEnd().minusMonths(3).withDayOfMonth(1);
        List<TxnView> txns = transactions.findInPeriod(s.getCustomerId(), s.getAccountId(), s.getCardId(),
                from.atStartOfDay().toInstant(ZoneOffset.UTC), s.getPeriodEnd().plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC));
        Map<String, Set<String>> months = new HashMap<>();
        Map<String, TxnView> sample = new HashMap<>();
        for (TxnView t : txns) {
            if (t.status() != TxnStatus.SUCCESS || t.direction() != TxnDirection.DEBIT) continue;
            String key = t.merchant() + "|" + t.amount();
            months.computeIfAbsent(key, k -> new HashSet<>()).add(t.date().atZone(ZoneOffset.UTC).toLocalDate().toString().substring(0, 7));
            sample.putIfAbsent(key, t);
        }
        return months.entrySet().stream().filter(e -> e.getValue().size() >= 2)
                .map(e -> new RecurringPayment(sample.get(e.getKey()).merchant(), sample.get(e.getKey()).amount(), e.getValue().size()))
                .sorted(Comparator.comparing(RecurringPayment::merchant)).collect(Collectors.toList());
    }

    private List<TxnView> periodTxns(AccountStatement s) {
        return transactions.findInPeriod(s.getCustomerId(), s.getAccountId(), s.getCardId(),
                s.getPeriodStart().atStartOfDay().toInstant(ZoneOffset.UTC),
                s.getPeriodEnd().plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC));
    }

    private static BigDecimal sum(List<TxnView> txns, TxnDirection d) {
        return txns.stream().filter(t -> t.direction() == d).map(TxnView::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private AccountStatement owned(String customerId, String statementId) {
        return statements.findByIdAndCustomerId(statementId, customerId)
                .orElseThrow(() -> DomainException.notFound("Statement " + statementId));
    }

    private StatementView view(AccountStatement s) {
        return new StatementView(s.getId(), s.getStatementType(), s.getAccountId(), s.getCardId(), s.getPeriodStart(),
                s.getPeriodEnd(), s.getOpeningBalance(), s.getClosingBalance(), s.getTotalDebits(), s.getTotalCredits(),
                "/api/statements/" + s.getId() + "/download?customerId=" + s.getCustomerId());
    }
}
