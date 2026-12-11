package com.agentic.orchestrator.workflow.dispute;

import com.agentic.orchestrator.tools.Schema;
import com.agentic.orchestrator.tools.SimpleTool;
import com.agentic.orchestrator.tools.ToolDefinition;
import com.agentic.orchestrator.tools.ToolProvider;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.List;

/** Tools exposed by the Dispute Management workflow. */
@Component
public class DisputeTools implements ToolProvider {

    private static final String DOMAIN = "disputes";
    private final DisputeService service;

    public DisputeTools(DisputeService service) {
        this.service = service;
    }

    @Override
    public List<ToolDefinition> tools() {
        return List.of(
            SimpleTool.read("getCustomerDisputes", DOMAIN, "List the customer's disputes with their status.")
                .handler((ctx, a) -> service.list(ctx.customerId())),

            SimpleTool.read("getDisputeDetails", DOMAIN,
                    "Get one dispute with its status, resolution and supporting documents.")
                .params(Schema.object().string("disputeId", "Dispute ID, for example DSP-1A2B3C4D.", true))
                .handler((ctx, a) -> service.details(ctx.customerId(), a.get("disputeId").asText())),

            SimpleTool.write("createTransactionDispute", DOMAIN,
                    "Raise a dispute against a transaction. Ask the customer for the reason if it is not clear.")
                .params(Schema.object()
                        .string("transactionId", "ID of the transaction to dispute.", true)
                        .enumeration("reasonCode", "Why the transaction is disputed.", true,
                                "UNAUTHORIZED", "DUPLICATE_CHARGE", "INCORRECT_AMOUNT", "SERVICE_NOT_RECEIVED",
                                "AMOUNT_DEBITED_BUT_FAILED", "OTHER")
                        .string("description", "What happened, in the customer's words.", false))
                .preview((ctx, a) -> service.previewCreate(ctx.customerId(), text(a, "transactionId"), text(a, "reasonCode"), text(a, "description")))
                .handler((ctx, a) -> service.create(ctx.customerId(), text(a, "transactionId"), text(a, "reasonCode"), text(a, "description"))),

            SimpleTool.write("addDisputeInformation", DOMAIN,
                    "Add a note or a document reference to an open dispute.")
                .params(Schema.object()
                        .string("disputeId", "Dispute ID.", true)
                        .string("note", "Supporting information in the customer's words.", false)
                        .string("fileName", "Name of an attached document, if any.", false))
                .preview((ctx, a) -> service.previewDocument(ctx.customerId(), text(a, "disputeId"), text(a, "fileName"), text(a, "note")))
                .handler((ctx, a) -> service.addDocument(ctx.customerId(), text(a, "disputeId"), text(a, "fileName"), text(a, "note")))
        );
    }

    private static String text(JsonNode n, String f) {
        JsonNode v = n.get(f);
        return v == null || v.isNull() ? null : v.asText();
    }
}
