package com.agentic.orchestrator.workflow.statement;

import com.agentic.orchestrator.tools.Schema;
import com.agentic.orchestrator.tools.SimpleTool;
import com.agentic.orchestrator.tools.ToolDefinition;
import com.agentic.orchestrator.tools.ToolProvider;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/** Tools exposed by the Statement Management workflow. */
@Component
public class StatementTools implements ToolProvider {

    private static final String DOMAIN = "statements";
    private final StatementService service;

    public StatementTools(StatementService service) {
        this.service = service;
    }

    @Override
    public List<ToolDefinition> tools() {
        return List.of(
            SimpleTool.read("getCustomerStatements", DOMAIN,
                    "List monthly statements of bank accounts or credit cards. Each includes opening and closing balance, total debits and credits, and a PDF download link. "
                            + "Set latestOnly to get the newest statement of each account or card. For a statement of a card, pass type CARD and optionally a cardId.")
                .params(Schema.object()
                        .enumeration("type", "ACCOUNT for bank account statements, CARD for credit card statements.", false, "ACCOUNT", "CARD")
                        .string("accountId", "Only this bank account.", false)
                        .string("cardId", "Only this credit card.", false)
                        .date("fromDate", "Statements overlapping this date or later.", false)
                        .date("toDate", "Statements overlapping this date or earlier.", false)
                        .bool("latestOnly", "True to return only the newest statement per account or card.", false))
                .handler((ctx, a) -> service.list(ctx.customerId(),
                        text(a, "type") == null ? null : StatementType.valueOf(text(a, "type")),
                        text(a, "accountId"), text(a, "cardId"), date(a, "fromDate"), date(a, "toDate"),
                        a.has("latestOnly") && a.get("latestOnly").asBoolean())),

            SimpleTool.read("getStatementSummary", DOMAIN,
                    "Summarize one statement: total debits and credits, spend by category, top merchants and recurring payments, all computed from the transactions of the statement period.")
                .params(Schema.object().string("statementId", "Statement ID, for example STM-10001.", true))
                .handler((ctx, a) -> service.summary(ctx.customerId(), a.get("statementId").asText()))
        );
    }

    private static String text(JsonNode n, String f) {
        JsonNode v = n.get(f);
        return v == null || v.isNull() ? null : v.asText();
    }

    private static LocalDate date(JsonNode n, String f) {
        String s = text(n, f);
        return s == null ? null : LocalDate.parse(s);
    }
}
