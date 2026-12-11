package com.agentic.orchestrator.seed;

import com.agentic.orchestrator.workflow.account.*;
import com.agentic.orchestrator.workflow.card.*;
import com.agentic.orchestrator.workflow.dispute.*;
import com.agentic.orchestrator.workflow.payment.*;
import com.agentic.orchestrator.workflow.profile.*;
import com.agentic.orchestrator.workflow.statement.*;
import com.agentic.orchestrator.workflow.transaction.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.util.*;

/**
 * Loads synthetic banking data when the database is empty: 10 customers with accounts, cards,
 * transactions (successful, failed, pending, reversed), payments, refunds, statements and disputes.
 * The data is deterministic so tests and demos behave the same on every start.
 */
@Component
@ConditionalOnProperty(name = "bankflow.seed-enabled", havingValue = "true", matchIfMissing = true)
public class DataSeeder implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DataSeeder.class);

    private record Person(String name, String city, String state, String pin, String email, String mobile) {}

    private static final List<Person> PEOPLE = List.of(
            new Person("Aarav Sharma", "Hyderabad", "Telangana", "500081", "aarav.sharma@example.com", "9876500001"),
            new Person("Diya Patel", "Ahmedabad", "Gujarat", "380015", "diya.patel@example.com", "9876500002"),
            new Person("Rohan Mehta", "Mumbai", "Maharashtra", "400050", "rohan.mehta@example.com", "9876500003"),
            new Person("Ananya Iyer", "Chennai", "Tamil Nadu", "600040", "ananya.iyer@example.com", "9876500004"),
            new Person("Kabir Singh", "Delhi", "Delhi", "110016", "kabir.singh@example.com", "9876500005"),
            new Person("Meera Nair", "Kochi", "Kerala", "682016", "meera.nair@example.com", "9876500006"),
            new Person("Vikram Rao", "Bengaluru", "Karnataka", "560034", "vikram.rao@example.com", "9876500007"),
            new Person("Sneha Reddy", "Hyderabad", "Telangana", "500034", "sneha.reddy@example.com", "9876500008"),
            new Person("Arjun Das", "Kolkata", "West Bengal", "700019", "arjun.das@example.com", "9876500009"),
            new Person("Pooja Joshi", "Pune", "Maharashtra", "411014", "pooja.joshi@example.com", "9876500010"));

    private record Merchant(String name, String category) {}

    private static final List<Merchant> MERCHANTS = List.of(
            new Merchant("Big Bazaar", "GROCERIES"), new Merchant("Reliance Fresh", "GROCERIES"),
            new Merchant("Swiggy", "DINING"), new Merchant("Zomato", "DINING"),
            new Merchant("Uber", "TRAVEL"), new Merchant("IRCTC", "TRAVEL"),
            new Merchant("Amazon", "SHOPPING"), new Merchant("Flipkart", "SHOPPING"),
            new Merchant("Indian Oil", "FUEL"), new Merchant("Apollo Pharmacy", "HEALTH"),
            new Merchant("BESCOM Electricity", "UTILITIES"), new Merchant("Airtel Broadband", "UTILITIES"),
            new Merchant("PVR Cinemas", "ENTERTAINMENT"));

    private static final String[][] FAILURES = {
            {"INSUFFICIENT_FUNDS", "Insufficient balance at the time of payment"},
            {"BANK_SERVER_TIMEOUT", "The beneficiary bank did not respond in time"},
            {"INCORRECT_PIN", "Incorrect UPI PIN entered too many times"},
            {"LIMIT_EXCEEDED", "Daily transaction limit exceeded"},
            {"NETWORK_ERROR", "Network error while processing the payment"}};

    private static final String[] ACCOUNT_CHANNELS = {"UPI", "NETBANKING", "IMPS", "UPI", "NEFT"};

    private final CustomerRepository customers;
    private final CustomerAddressRepository addresses;
    private final CustomerContactRepository contacts;
    private final BankAccountRepository accounts;
    private final CreditCardRepository cards;
    private final BankTransactionRepository txns;
    private final PaymentRepository payments;
    private final RefundRepository refunds;
    private final AccountStatementRepository statements;
    private final DisputeRepository disputes;
    private final DisputeDocumentRepository documents;
    private final TransactionTemplate tx;

    private final Random rnd = new Random(42);
    private int txnSeq = 100000;
    private int accSeq = 1000;
    private int cardSeq = 2000;
    private int stmSeq = 10000;
    private int payRefSeq = 0;

    public DataSeeder(CustomerRepository customers, CustomerAddressRepository addresses, CustomerContactRepository contacts,
                      BankAccountRepository accounts, CreditCardRepository cards, BankTransactionRepository txns,
                      PaymentRepository payments, RefundRepository refunds, AccountStatementRepository statements,
                      DisputeRepository disputes, DisputeDocumentRepository documents, TransactionTemplate tx) {
        this.customers = customers;
        this.addresses = addresses;
        this.contacts = contacts;
        this.accounts = accounts;
        this.cards = cards;
        this.txns = txns;
        this.payments = payments;
        this.refunds = refunds;
        this.statements = statements;
        this.disputes = disputes;
        this.documents = documents;
        this.tx = tx;
    }

    @Override
    public void run(String... args) {
        if (customers.count() > 0) {
            log.info("Seed skipped: data already present");
            return;
        }
        tx.executeWithoutResult(s -> seed());
        log.info("Seeded {} customers, {} accounts, {} cards, {} transactions",
                customers.count(), accounts.count(), cards.count(), txns.count());
    }

    private void seed() {
        Instant now = Instant.now();
        for (int i = 0; i < PEOPLE.size(); i++) {
            Person p = PEOPLE.get(i);
            String cid = String.format("C%03d", i + 1);
            createCustomer(cid, p, i, now);
            List<BankAccount> accs = createAccounts(cid, i, now);
            List<CreditCard> crds = createCards(cid, i, now);
            createTransactions(cid, i, accs, crds, now);
        }
        createStatements(now);
        createDisputes(now);
    }

    private void createCustomer(String cid, Person p, int idx, Instant now) {
        Customer c = new Customer();
        c.setId(cid);
        c.setFullName(p.name());
        c.setDateOfBirth(LocalDate.of(1980 + idx * 2, 1 + idx, 5 + idx));
        c.setKycStatus(idx == 3 ? KycStatus.PENDING : idx == 8 ? KycStatus.EXPIRED : KycStatus.VERIFIED);
        c.setKycVerifiedAt(idx == 3 ? null : now.minus(200 + idx * 20L, java.time.temporal.ChronoUnit.DAYS));
        c.setSegment(idx % 3 == 0 ? "PREMIER" : idx % 3 == 1 ? "CLASSIC" : "SALARY");
        c.setPreferredLanguage(idx % 4 == 3 ? "hi" : "en");
        c.setNotifyEmail(true);
        c.setNotifySms(idx % 2 == 0);
        c.setStatementDelivery(idx % 2 == 0 ? "EMAIL" : "POST");
        c.setCreatedAt(now.minus(900, java.time.temporal.ChronoUnit.DAYS));
        customers.save(c);

        for (AddressType type : AddressType.values()) {
            CustomerAddress a = new CustomerAddress();
            a.setId(cid + "-ADDR-" + type);
            a.setCustomerId(cid);
            a.setAddressType(type);
            a.setLine1((10 + idx * 7) + ", " + (type == AddressType.RESIDENTIAL ? "Lake View Residency" : "Commerce Tower"));
            a.setLine2(type == AddressType.RESIDENTIAL ? "Road No. " + (idx + 2) : "Business Park");
            a.setCity(p.city());
            a.setState(p.state());
            a.setPostalCode(type == AddressType.RESIDENTIAL ? p.pin() : String.valueOf(Integer.parseInt(p.pin()) + 1));
            a.setCountry("India");
            a.setUpdatedAt(now.minus(120, java.time.temporal.ChronoUnit.DAYS));
            addresses.save(a);
        }
        CustomerContact ct = new CustomerContact();
        ct.setId(cid + "-CONTACT");
        ct.setCustomerId(cid);
        ct.setEmail(p.email());
        ct.setMobile(p.mobile());
        ct.setUpdatedAt(now.minus(120, java.time.temporal.ChronoUnit.DAYS));
        contacts.save(ct);
    }

    private List<BankAccount> createAccounts(String cid, int idx, Instant now) {
        int count = idx % 3 == 2 ? 3 : 2;
        AccountType[] types = {AccountType.SAVINGS, idx % 2 == 0 ? AccountType.SALARY : AccountType.CURRENT, AccountType.CURRENT};
        List<BankAccount> list = new ArrayList<>();
        for (int k = 0; k < count; k++) {
            BankAccount a = new BankAccount();
            a.setId("ACC-" + (++accSeq));
            a.setCustomerId(cid);
            a.setAccountNumberMasked("XXXXXX" + String.format("%04d", 1000 + rnd.nextInt(9000)));
            a.setAccountType(types[k]);
            a.setStatus(idx == 8 && k == 1 ? AccountStatus.DORMANT : AccountStatus.ACTIVE);
            a.setCurrency("INR");
            BigDecimal bal = money(15000 + rnd.nextInt(480000));
            a.setBalance(bal);
            a.setAvailableBalance(bal.subtract(money(rnd.nextInt(5000))));
            a.setDailyTransferLimit(money(k == 0 ? 200000 : 500000));
            a.setDailyWithdrawalLimit(money(k == 0 ? 50000 : 100000));
            a.setBranch(PEOPLE.get(idx).city() + " Main Branch");
            a.setOpenedOn(LocalDate.now().minusDays(400 + rnd.nextInt(1500)));
            list.add(accounts.save(a));
        }
        return list;
    }

    private List<CreditCard> createCards(String cid, int idx, Instant now) {
        int count = 1 + idx % 3;
        String[] nets = {"VISA", "MASTERCARD", "RUPAY"};
        String[] products = {"Platinum Rewards", "Travel Plus", "Everyday Cashback"};
        List<CreditCard> list = new ArrayList<>();
        for (int k = 0; k < count; k++) {
            CreditCard c = new CreditCard();
            c.setId("CARD-" + (++cardSeq));
            c.setCustomerId(cid);
            c.setCardLast4(idx == 0 && k == 0 ? "1234" : String.format("%04d", 1000 + rnd.nextInt(9000)));
            c.setNetwork(nets[(idx + k) % 3]);
            c.setProductName(products[k % 3]);
            c.setStatus(idx == 5 && k == 0 ? CardStatus.BLOCKED : CardStatus.ACTIVE);
            BigDecimal limit = money(100000 + 50000L * rnd.nextInt(8));
            BigDecimal out = money(rnd.nextInt(60000));
            c.setCreditLimit(limit);
            c.setOutstandingAmount(out);
            c.setAvailableCredit(limit.subtract(out));
            c.setMinimumDue(out.multiply(new BigDecimal("0.05")).setScale(2, RoundingMode.HALF_UP));
            c.setBillingCycleDay(1 + (idx * 3 + k * 5) % 28);
            c.setPaymentDueDate(LocalDate.now().plusDays(5 + rnd.nextInt(20)));
            c.setIssuedOn(LocalDate.now().minusDays(300 + rnd.nextInt(900)));
            c.setExpiryMonth(1 + rnd.nextInt(12));
            c.setExpiryYear(LocalDate.now().getYear() + 2 + rnd.nextInt(3));
            list.add(cards.save(c));
        }
        return list;
    }

    private void createTransactions(String cid, int idx, List<BankAccount> accs, List<CreditCard> crds, Instant now) {
        BankAccount main = accs.get(0);
        BankAccount salaryAcc = accs.get(accs.size() > 1 ? 1 : 0);
        LocalDate today = LocalDate.now(ZoneOffset.UTC);

        // Monthly recurring items for the last four months (current month included).
        for (int m = 0; m < 4; m++) {
            LocalDate base = today.minusMonths(m);
            Instant salaryDay = base.withDayOfMonth(1).atTime(9, 30).toInstant(ZoneOffset.UTC);
            if (salaryDay.isBefore(now)) {
                save(cid, salaryAcc.getId(), null, salaryDay, money(60000 + idx * 5000L), TxnDirection.CREDIT, "NEFT",
                        "SALARY", "Employer Payroll", "Monthly salary", TxnStatus.SUCCESS, idx, -1);
            }
            Instant rentDay = base.withDayOfMonth(5).atTime(11, 0).toInstant(ZoneOffset.UTC);
            if (rentDay.isBefore(now)) {
                save(cid, main.getId(), null, rentDay, money(15000 + idx * 1000L), TxnDirection.DEBIT, "NEFT",
                        "RENT", "Landlord Transfer", "Monthly rent", TxnStatus.SUCCESS, idx, -1);
            }
            Instant subDay = base.withDayOfMonth(10).atTime(8, 0).toInstant(ZoneOffset.UTC);
            if (subDay.isBefore(now)) {
                String card = crds.get(0).getId();
                save(cid, null, card, subDay, money(649), TxnDirection.DEBIT, "CARD", "ENTERTAINMENT",
                        "Netflix", "Subscription", TxnStatus.SUCCESS, idx, -1);
            }
        }

        // Spending, with a fixed mix of statuses so every customer has failed, pending and reversed items.
        int failedCount = 0;
        for (int k = 0; k < 14; k++) {
            Merchant mer = MERCHANTS.get(rnd.nextInt(MERCHANTS.size()));
            int daysAgo = k < 2 ? 3 + rnd.nextInt(22) : 1 + rnd.nextInt(95);
            Instant when = now.minus(daysAgo, java.time.temporal.ChronoUnit.DAYS).minusSeconds(rnd.nextInt(80000));
            TxnStatus status = k < 2 ? TxnStatus.FAILED : k == 2 ? TxnStatus.PENDING : k == 3 ? TxnStatus.REVERSED
                    : rnd.nextInt(100) < 5 ? TxnStatus.FAILED : TxnStatus.SUCCESS;
            boolean onCard = rnd.nextBoolean();
            BigDecimal amount = money(150 + rnd.nextInt(k == 4 ? 20000 : 6000));
            int failIdx = status == TxnStatus.FAILED ? failedCount++ : -1;
            if (onCard) {
                save(cid, null, crds.get(rnd.nextInt(crds.size())).getId(), when, amount, TxnDirection.DEBIT, "CARD",
                        mer.category(), mer.name(), "Card purchase", status, idx, failIdx);
            } else {
                save(cid, main.getId(), null, when, amount, TxnDirection.DEBIT, ACCOUNT_CHANNELS[rnd.nextInt(ACCOUNT_CHANNELS.length)],
                        mer.category(), mer.name(), "Payment to " + mer.name(), status, idx, failIdx);
            }
        }

        // A possible duplicate charge for the first customer, to exercise duplicate detection.
        if (idx == 0) {
            Instant t = now.minus(6, java.time.temporal.ChronoUnit.DAYS);
            String card = crds.get(0).getId();
            save(cid, null, card, t, money(549), TxnDirection.DEBIT, "CARD", "DINING", "Swiggy", "Card purchase", TxnStatus.SUCCESS, idx, -1);
            save(cid, null, card, t.plusSeconds(240), money(549), TxnDirection.DEBIT, "CARD", "DINING", "Swiggy", "Card purchase", TxnStatus.SUCCESS, idx, -1);
        }
    }

    private void save(String cid, String accountId, String cardId, Instant when, BigDecimal amount, TxnDirection dir,
                      String channel, String category, String merchant, String description, TxnStatus status,
                      int custIdx, int failIdx) {
        BankTransaction t = new BankTransaction();
        t.setId("TXN-" + (++txnSeq));
        t.setCustomerId(cid);
        t.setAccountId(accountId);
        t.setCardId(cardId);
        t.setTxnDate(when);
        t.setAmount(amount);
        t.setDirection(dir);
        t.setChannel(channel);
        t.setCategory(category);
        t.setMerchant(merchant);
        t.setDescription(description);
        t.setStatus(status);
        t.setReferenceNo(String.format("%012d", 100000000000L + (++payRefSeq) * 7919L));
        txns.save(t);

        if (dir != TxnDirection.DEBIT) return;
        Payment p = new Payment();
        p.setId("PAY-" + t.getId().substring(4));
        p.setTransactionId(t.getId());
        p.setCustomerId(cid);
        p.setMethod(channel);
        p.setCreatedAt(when);
        p.setReversalStatus(ReversalStatus.NONE);
        switch (status) {
            case SUCCESS -> p.setStatus(PaymentStatus.COMPLETED);
            case PENDING -> p.setStatus(PaymentStatus.PENDING);
            case REVERSED -> {
                p.setStatus(PaymentStatus.REVERSED);
                p.setReversalStatus(ReversalStatus.REVERSED);
            }
            case FAILED -> {
                p.setStatus(PaymentStatus.FAILED);
                String[] f = FAILURES[(custIdx + failIdx) % FAILURES.length];
                p.setFailureCode(f[0]);
                p.setFailureReason(f[1]);
                int pattern = (custIdx + failIdx) % 3;
                p.setReversalStatus(pattern == 0 ? ReversalStatus.NONE : pattern == 1 ? ReversalStatus.PENDING_REVERSAL : ReversalStatus.REVERSED);
                if (failIdx == 0 && custIdx % 3 == 1) {
                    p.setReversalStatus(ReversalStatus.REVERSED);
                    saveRefund(cid, t, RefundStatus.COMPLETED, when.plusSeconds(86400 * 3L));
                } else if (failIdx == 0 && custIdx % 3 == 2) {
                    p.setReversalStatus(ReversalStatus.NONE);
                    saveRefund(cid, t, RefundStatus.REQUESTED, when.plusSeconds(86400L));
                }
            }
        }
        payments.save(p);
    }

    private void saveRefund(String cid, BankTransaction t, RefundStatus status, Instant at) {
        Refund r = new Refund();
        r.setId("RFD-" + t.getId().substring(4));
        r.setTransactionId(t.getId());
        r.setCustomerId(cid);
        r.setAmount(t.getAmount());
        r.setStatus(status);
        r.setReason("Failed transaction, amount not reversed");
        r.setIdempotencyKey("refund:" + cid + ":" + t.getId() + ":1");
        r.setRequestedAt(at);
        r.setCompletedAt(status == RefundStatus.COMPLETED ? at.plusSeconds(86400) : null);
        refunds.save(r);
    }

    private void createStatements(Instant now) {
        LocalDate firstOfThisMonth = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1);
        List<BankAccount> allAccounts = accounts.findAll();
        List<CreditCard> allCards = cards.findAll();
        for (BankAccount a : allAccounts) {
            BigDecimal opening = money(20000 + rnd.nextInt(100000));
            for (int m = 3; m >= 1; m--) {
                LocalDate start = firstOfThisMonth.minusMonths(m);
                BigDecimal[] totals = totals(a.getCustomerId(), a.getId(), null, start);
                BigDecimal closing = opening.add(totals[1]).subtract(totals[0]);
                statement(a.getCustomerId(), StatementType.ACCOUNT, a.getId(), null, start, opening, closing, totals, now);
                opening = closing;
            }
        }
        for (CreditCard c : allCards) {
            BigDecimal opening = money(rnd.nextInt(30000));
            for (int m = 3; m >= 1; m--) {
                LocalDate start = firstOfThisMonth.minusMonths(m);
                BigDecimal[] totals = totals(c.getCustomerId(), null, c.getId(), start);
                BigDecimal closing = opening.add(totals[0]).subtract(totals[1]);
                statement(c.getCustomerId(), StatementType.CARD, null, c.getId(), start, opening, closing, totals, now);
                opening = closing;
            }
        }
    }

    private BigDecimal[] totals(String cid, String accountId, String cardId, LocalDate start) {
        Instant from = start.atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant to = start.plusMonths(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        BigDecimal debits = BigDecimal.ZERO;
        BigDecimal credits = BigDecimal.ZERO;
        for (BankTransaction t : txns.findAll()) {
            if (!t.getCustomerId().equals(cid) || t.getStatus() != TxnStatus.SUCCESS) continue;
            if (accountId != null && !accountId.equals(t.getAccountId())) continue;
            if (cardId != null && !cardId.equals(t.getCardId())) continue;
            if (t.getTxnDate().isBefore(from) || !t.getTxnDate().isBefore(to)) continue;
            if (t.getDirection() == TxnDirection.DEBIT) debits = debits.add(t.getAmount());
            else credits = credits.add(t.getAmount());
        }
        return new BigDecimal[]{debits, credits};
    }

    private void statement(String cid, StatementType type, String accountId, String cardId, LocalDate start,
                           BigDecimal opening, BigDecimal closing, BigDecimal[] totals, Instant now) {
        AccountStatement s = new AccountStatement();
        s.setId("STM-" + (++stmSeq));
        s.setCustomerId(cid);
        s.setStatementType(type);
        s.setAccountId(accountId);
        s.setCardId(cardId);
        s.setPeriodStart(start);
        s.setPeriodEnd(start.plusMonths(1).minusDays(1));
        s.setOpeningBalance(opening);
        s.setClosingBalance(closing);
        s.setTotalDebits(totals[0]);
        s.setTotalCredits(totals[1]);
        s.setGeneratedAt(start.plusMonths(1).atStartOfDay().toInstant(ZoneOffset.UTC));
        statements.save(s);
    }

    private void createDisputes(Instant now) {
        dispute("C001", DisputeStatus.UNDER_REVIEW, "DUPLICATE_CHARGE", "Charged twice by the same merchant within minutes.", null, true, now);
        dispute("C002", DisputeStatus.OPEN, "UNAUTHORIZED", "I did not make this purchase.", null, false, now);
        dispute("C003", DisputeStatus.RESOLVED_IN_FAVOUR, "SERVICE_NOT_RECEIVED", "The order was never delivered.", "Merchant refund credited to the account.", false, now);
        dispute("C005", DisputeStatus.RESOLVED_REJECTED, "INCORRECT_AMOUNT", "Amount differs from the bill.", "Merchant invoice matched the charged amount.", false, now);
    }

    private void dispute(String cid, DisputeStatus status, String reason, String desc, String resolution, boolean withDoc, Instant now) {
        BankTransaction t = txns.findAll().stream()
                .filter(x -> x.getCustomerId().equals(cid) && x.getStatus() == TxnStatus.SUCCESS && x.getDirection() == TxnDirection.DEBIT
                        && x.getCategory().equals(cid.equals("C001") ? "DINING" : x.getCategory()))
                .findFirst().orElseThrow();
        Dispute d = new Dispute();
        d.setId("DSP-" + t.getId().substring(4));
        d.setCustomerId(cid);
        d.setTransactionId(t.getId());
        d.setReasonCode(reason);
        d.setDescription(desc);
        d.setStatus(status);
        d.setResolution(resolution);
        d.setCreatedAt(now.minus(5, java.time.temporal.ChronoUnit.DAYS));
        d.setUpdatedAt(now.minus(2, java.time.temporal.ChronoUnit.DAYS));
        disputes.save(d);
        if (withDoc) {
            DisputeDocument doc = new DisputeDocument();
            doc.setId("DOC-" + d.getId().substring(4));
            doc.setDisputeId(d.getId());
            doc.setFileName("card-statement-extract.pdf");
            doc.setNote("Both charges appear on my statement.");
            doc.setAddedAt(now.minus(4, java.time.temporal.ChronoUnit.DAYS));
            documents.save(doc);
        }
    }

    private static BigDecimal money(long v) {
        return BigDecimal.valueOf(v).setScale(2, RoundingMode.UNNECESSARY);
    }
}
