package com.agentic.orchestrator.workflow.transaction;

import com.agentic.orchestrator.tools.Schema;
import com.agentic.orchestrator.tools.SimpleTool;
import com.agentic.orchestrator.tools.ToolDefinition;
import com.agentic.orchestrator.tools.ToolProvider;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Tools exposed by the Transaction Management workflow. */
@Component
public class TransactionTools implements ToolProvider {

    private static final String DOMAIN = "transactions";
    private final TransactionService service;

    public TransactionTools(TransactionService service) {
        this.service = service;
    }

    @Override
    public List<ToolDefinition> tools() {
        Schema search = Schema.object()
                .string("accountId", "Only transactions of this bank account.", false)
                .string("cardId", "Only transactions of this credit card.", false)
                .date("fromDate", "Earliest transaction date.", false)
                .date("toDate", "Latest transaction date.", false)
                .number("minAmount", "Minimum amount.", false)
                .number("maxAmount", "Maximum amount.", false)
                .enumeration("status", "Transaction status.", false, "SUCCESS", "FAILED", "PENDING", "REVERSED")
                .enumeration("direction", "DEBIT for money out, CREDIT for money in.", false, "DEBIT", "CREDIT")
                .enumeration("channel", "Payment channel.", false, "UPI", "CARD", "NEFT", "IMPS", "ATM", "NETBANKING")
                .string("category", "Spending category, for example GROCERIES, TRAVEL, DINING, UTILITIES, SHOPPING, FUEL, ENTERTAINMENT, HEALTH, RENT, SALARY, EMI, TRANSFER.", false)
                .string("keyword", "Text to look for in the merchant or description.", false)
                .integer("limit", "Maximum rows to return, default 20, maximum 100. Newest first.", false);
        Schema failedSchema = Schema.object()
                .integer("days", "Look back this many days from today.", false)
                .date("fromDate", "Earliest date.", false)
                .date("toDate", "Latest date.", false)
                .integer("limit", "Maximum rows, default 20.", false);

        return List.of(
            SimpleTool.read("getCustomerTransactions", DOMAIN,
                    "Search the customer's transaction history. Supports filters on account, card, dates, amount, status, direction, channel, category and keyword. Returns the newest first.")
                .params(search)
                .handler((ctx, a) -> service.search(ctx.customerId(), filter(a))),

            SimpleTool.read("getFailedTransactions", DOMAIN,
                    "List the customer's failed transactions, optionally for the last N days or a date range.")
                .params(failedSchema)
                .handler((ctx, a) -> service.failed(ctx.customerId(), integer(a, "days"), date(a, "fromDate"), date(a, "toDate"), integer(a, "limit"))),

            SimpleTool.read("getPendingTransactions", DOMAIN, "List the customer's pending transactions.")
                .params(Schema.object().integer("limit", "Maximum rows, default 20.", false))
                .handler((ctx, a) -> service.pending(ctx.customerId(), integer(a, "limit"))),

            SimpleTool.read("getTransactionDetails", DOMAIN, "Get the details of one transaction by its ID.")
                .params(Schema.object().string("transactionId", "Transaction ID, for example TXN-100001.", true))
                .handler((ctx, a) -> service.details(ctx.customerId(), a.get("transactionId").asText())),

            SimpleTool.read("getTransactionsByIds", DOMAIN,
                    "Get several transactions by ID. Use it for follow-ups such as 'which of these failed?' using IDs from earlier in the conversation.")
                .params(Schema.object().stringArray("transactionIds", "Transaction IDs.", true))
                .handler((ctx, a) -> service.findOwned(ctx.customerId(), strings(a, "transactionIds"))),

            SimpleTool.read("findDuplicateTransactions", DOMAIN,
                    "Find possible duplicate debits: same merchant and amount from the same account or card within 24 hours.")
                .params(Schema.object().integer("days", "Look back this many days, default 90.", false))
                .handler((ctx, a) -> service.duplicates(ctx.customerId(), integer(a, "days"))),

            SimpleTool.read("analyzeSpending", DOMAIN,
                    "Analyze spending over the last N months: monthly totals, totals by category, trend versus the previous month, and top category. All figures are computed from the transaction records.")
                .params(Schema.object()
                        .integer("months", "Number of months including the current one, default 3, maximum 12.", false)
                        .string("accountId", "Limit to one bank account.", false)
                        .string("cardId", "Limit to one credit card.", false))
                .handler((ctx, a) -> service.analyzeSpending(ctx.customerId(), integer(a, "months"), text(a, "accountId"), text(a, "cardId")))
        );
    }

    private static TxnFilter filter(JsonNode a) {
        return new TxnFilter(text(a, "accountId"), text(a, "cardId"), date(a, "fromDate"), date(a, "toDate"),
                decimal(a, "minAmount"), decimal(a, "maxAmount"),
                text(a, "status") == null ? null : TxnStatus.valueOf(text(a, "status")),
                text(a, "direction") == null ? null : TxnDirection.valueOf(text(a, "direction")),
                text(a, "channel"), text(a, "category"), text(a, "keyword"), integer(a, "limit"));
    }

    static String text(JsonNode n, String f) {
        JsonNode v = n.get(f);
        return v == null || v.isNull() ? null : v.asText();
    }

    static Integer integer(JsonNode n, String f) {
        JsonNode v = n.get(f);
        return v == null || v.isNull() ? null : v.asInt();
    }

    static BigDecimal decimal(JsonNode n, String f) {
        JsonNode v = n.get(f);
        return v == null || v.isNull() ? null : v.decimalValue();
    }

    static LocalDate date(JsonNode n, String f) {
        String s = text(n, f);
        return s == null ? null : LocalDate.parse(s);
    }

    static List<String> strings(JsonNode n, String f) {
        List<String> out = new ArrayList<>();
        JsonNode arr = n.get(f);
        if (arr != null) arr.forEach(x -> out.add(x.asText()));
        return out;
    }
}
