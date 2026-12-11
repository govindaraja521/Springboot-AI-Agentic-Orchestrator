package com.agentic.orchestrator.workflow.transaction;

import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.common.util.Masking;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.*;
import java.util.stream.Collectors;

/** Transaction Management workflow. Owns bank transactions. */
@Service
@Transactional(readOnly = true)
public class TransactionService implements TransactionLookup {

    static final int DEFAULT_LIMIT = 20;
    static final int MAX_LIMIT = 100;

    private final BankTransactionRepository repo;

    public TransactionService(BankTransactionRepository repo) {
        this.repo = repo;
    }

    public List<TxnView> search(String customerId, TxnFilter f) {
        int limit = f.limit() == null ? DEFAULT_LIMIT : Math.max(1, Math.min(f.limit(), MAX_LIMIT));
        return query(customerId, f, limit);
    }

    private List<TxnView> query(String customerId, TxnFilter f, int limit) {
        Specification<BankTransaction> spec = (root, q, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("customerId"), customerId));
            if (f.accountId() != null) p.add(cb.equal(root.get("accountId"), f.accountId()));
            if (f.cardId() != null) p.add(cb.equal(root.get("cardId"), f.cardId()));
            if (f.fromDate() != null) p.add(cb.greaterThanOrEqualTo(root.get("txnDate"), start(f.fromDate())));
            if (f.toDate() != null) p.add(cb.lessThan(root.get("txnDate"), start(f.toDate().plusDays(1))));
            if (f.minAmount() != null) p.add(cb.greaterThanOrEqualTo(root.get("amount"), f.minAmount()));
            if (f.maxAmount() != null) p.add(cb.lessThanOrEqualTo(root.get("amount"), f.maxAmount()));
            if (f.status() != null) p.add(cb.equal(root.get("status"), f.status()));
            if (f.direction() != null) p.add(cb.equal(root.get("direction"), f.direction()));
            if (f.channel() != null) p.add(cb.equal(cb.upper(root.get("channel")), f.channel().toUpperCase()));
            if (f.category() != null) p.add(cb.equal(cb.upper(root.get("category")), f.category().toUpperCase()));
            if (f.keyword() != null && !f.keyword().isBlank()) {
                String like = "%" + f.keyword().toLowerCase() + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("merchant")), like), cb.like(cb.lower(root.get("description")), like)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        return repo.findAll(spec, PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "txnDate"))).stream()
                .map(this::view).toList();
    }

    public List<TxnView> failed(String customerId, Integer days, LocalDate from, LocalDate to, Integer limit) {
        return byStatus(customerId, TxnStatus.FAILED, days, from, to, limit);
    }

    public List<TxnView> pending(String customerId, Integer limit) {
        return byStatus(customerId, TxnStatus.PENDING, null, null, null, limit);
    }

    public TxnView details(String customerId, String transactionId) {
        return findOwned(customerId, transactionId).orElseThrow(() -> DomainException.notFound("Transaction " + transactionId));
    }

    /** Debits with the same merchant, amount and source within 24 hours of each other. */
    public List<Map<String, Object>> duplicates(String customerId, Integer days) {
        int d = days == null ? 90 : Math.max(1, Math.min(days, 365));
        LocalDate from = LocalDate.now(ZoneOffset.UTC).minusDays(d);
        List<TxnView> debits = search(customerId, new TxnFilter(null, null, from, null, null, null, null,
                TxnDirection.DEBIT, null, null, null, MAX_LIMIT)).stream()
                .filter(t -> t.status() == TxnStatus.SUCCESS || t.status() == TxnStatus.PENDING).toList();
        Map<String, List<TxnView>> grouped = debits.stream().collect(Collectors.groupingBy(
                t -> t.merchant() + "|" + t.amount() + "|" + (t.accountId() == null ? t.cardId() : t.accountId())));
        List<Map<String, Object>> out = new ArrayList<>();
        for (List<TxnView> g : grouped.values()) {
            if (g.size() < 2) continue;
            List<TxnView> sorted = g.stream().sorted(Comparator.comparing(TxnView::date)).toList();
            List<TxnView> cluster = new ArrayList<>();
            for (int i = 1; i < sorted.size(); i++) {
                if (Duration.between(sorted.get(i - 1).date(), sorted.get(i).date()).toHours() < 24) {
                    if (!cluster.contains(sorted.get(i - 1))) cluster.add(sorted.get(i - 1));
                    cluster.add(sorted.get(i));
                }
            }
            if (cluster.size() >= 2) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("merchant", cluster.get(0).merchant());
                m.put("amount", cluster.get(0).amount());
                m.put("count", cluster.size());
                m.put("transactions", cluster);
                out.add(m);
            }
        }
        return out;
    }

    /** Monthly spend (successful debits) by category, with trend, computed from the transaction records. */
    public Map<String, Object> analyzeSpending(String customerId, Integer months, String accountId, String cardId) {
        int n = months == null ? 3 : Math.max(1, Math.min(months, 12));
        YearMonth last = YearMonth.now(ZoneOffset.UTC);
        YearMonth first = last.minusMonths(n - 1L);
        List<TxnView> debits = query(customerId, new TxnFilter(accountId, cardId, first.atDay(1), last.atEndOfMonth(), null, null,
                TxnStatus.SUCCESS, TxnDirection.DEBIT, null, null, null, null), 2000);
        Map<YearMonth, BigDecimal> totals = new TreeMap<>();
        Map<YearMonth, Map<String, BigDecimal>> byCat = new TreeMap<>();
        for (YearMonth m = first; !m.isAfter(last); m = m.plusMonths(1)) {
            totals.put(m, BigDecimal.ZERO);
            byCat.put(m, new TreeMap<>());
        }
        for (TxnView t : debits) {
            YearMonth m = YearMonth.from(t.date().atZone(ZoneOffset.UTC));
            totals.merge(m, t.amount(), BigDecimal::add);
            byCat.get(m).merge(t.category(), t.amount(), BigDecimal::add);
        }
        List<Map<String, Object>> monthly = new ArrayList<>();
        BigDecimal prev = null;
        for (Map.Entry<YearMonth, BigDecimal> e : totals.entrySet()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("month", e.getKey().toString());
            row.put("totalSpend", e.getValue());
            row.put("byCategory", byCat.get(e.getKey()));
            if (prev != null && prev.signum() > 0) {
                row.put("changeVsPreviousMonthPercent",
                        e.getValue().subtract(prev).multiply(BigDecimal.valueOf(100)).divide(prev, 1, RoundingMode.HALF_UP));
            }
            prev = e.getValue();
            monthly.add(row);
        }
        Map<String, BigDecimal> overall = new TreeMap<>();
        byCat.values().forEach(m -> m.forEach((k, v) -> overall.merge(k, v, BigDecimal::add)));
        BigDecimal grand = totals.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fromMonth", first.toString());
        out.put("toMonth", last.toString());
        out.put("transactionCount", debits.size());
        out.put("totalSpend", grand);
        out.put("averageMonthlySpend", grand.divide(BigDecimal.valueOf(n), 2, RoundingMode.HALF_UP));
        out.put("monthly", monthly);
        out.put("totalByCategory", overall);
        overall.entrySet().stream().max(Map.Entry.comparingByValue())
                .ifPresent(e -> out.put("topCategory", e.getKey()));
        return out;
    }

    @Override
    public Optional<TxnView> findOwned(String customerId, String transactionId) {
        return repo.findByIdAndCustomerId(transactionId, customerId).map(this::view);
    }

    @Override
    public List<TxnView> findOwned(String customerId, List<String> transactionIds) {
        if (transactionIds == null || transactionIds.isEmpty()) return List.of();
        return repo.findByCustomerIdAndIdIn(customerId, transactionIds).stream()
                .sorted(Comparator.comparing(BankTransaction::getTxnDate).reversed()).map(this::view).toList();
    }

    @Override
    public List<TxnView> findInPeriod(String customerId, String accountId, String cardId, Instant from, Instant to) {
        Specification<BankTransaction> spec = (root, q, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("customerId"), customerId));
            if (accountId != null) p.add(cb.equal(root.get("accountId"), accountId));
            if (cardId != null) p.add(cb.equal(root.get("cardId"), cardId));
            p.add(cb.greaterThanOrEqualTo(root.get("txnDate"), from));
            p.add(cb.lessThan(root.get("txnDate"), to));
            return cb.and(p.toArray(new Predicate[0]));
        };
        return repo.findAll(spec, Sort.by("txnDate")).stream().map(this::view).toList();
    }

    private List<TxnView> byStatus(String customerId, TxnStatus status, Integer days, LocalDate from, LocalDate to, Integer limit) {
        LocalDate f = from;
        if (f == null && days != null) f = LocalDate.now(ZoneOffset.UTC).minusDays(Math.max(1, days));
        return search(customerId, new TxnFilter(null, null, f, to, null, null, status, null, null, null, null, limit));
    }

    private static Instant start(LocalDate d) {
        return d.atStartOfDay().toInstant(ZoneOffset.UTC);
    }

    private TxnView view(BankTransaction t) {
        String ref = t.getReferenceNo() == null ? null : "XXXX" + Masking.last4(t.getReferenceNo());
        return new TxnView(t.getId(), t.getTxnDate(), t.getAmount(), t.getDirection(), t.getChannel(), t.getCategory(),
                t.getMerchant(), t.getDescription(), t.getStatus(), ref, t.getAccountId(), t.getCardId());
    }
}

