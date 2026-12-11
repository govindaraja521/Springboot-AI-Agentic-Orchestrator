package com.agentic.orchestrator.workflow.card;

import com.agentic.orchestrator.tools.Schema;
import com.agentic.orchestrator.tools.SimpleTool;
import com.agentic.orchestrator.tools.ToolDefinition;
import com.agentic.orchestrator.tools.ToolProvider;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.List;

/** Tools exposed by the Credit Card workflow. */
@Component
public class CardTools implements ToolProvider {

    private static final String DOMAIN = "cards";
    private final CardService service;

    public CardTools(CardService service) {
        this.service = service;
    }

    @Override
    public List<ToolDefinition> tools() {
        Schema byCard = Schema.object().string("cardId", "Card ID, for example CARD-2001. Use getCustomerCreditCards to find it.", true);
        Schema cardRef = Schema.object()
                .string("cardId", "Card ID, for example CARD-2001.", false)
                .string("lastFour", "Last four digits of the card, if the customer gave them instead of the ID.", false)
                .string("reason", "Why the customer wants this, if stated.", false);
        return List.of(
            SimpleTool.read("getCustomerCreditCards", DOMAIN,
                    "List all of the customer's credit cards with masked numbers, status, limit, available credit and outstanding amount.")
                .handler((ctx, a) -> service.list(ctx.customerId())),

            SimpleTool.read("getCreditCardDetails", DOMAIN, "Get the details of one credit card.")
                .params(byCard)
                .handler((ctx, a) -> service.details(ctx.customerId(), a.get("cardId").asText())),

            SimpleTool.read("getCreditCardSummary", DOMAIN,
                    "Get the billing summary of one credit card: limit, available credit, outstanding amount, minimum due, billing cycle and payment due date.")
                .params(byCard)
                .handler((ctx, a) -> service.summary(ctx.customerId(), a.get("cardId").asText())),

            SimpleTool.write("blockCreditCard", DOMAIN,
                    "Block a credit card. Provide the card ID or its last four digits.")
                .params(cardRef)
                .preview((ctx, a) -> service.previewBlock(ctx.customerId(), resolve(ctx.customerId(), a)))
                .handler((ctx, a) -> service.block(ctx.customerId(), resolve(ctx.customerId(), a))),

            SimpleTool.write("requestCardReplacement", DOMAIN,
                    "Request a replacement for a credit card. Provide the card ID or its last four digits.")
                .params(cardRef)
                .preview((ctx, a) -> service.previewReplacement(ctx.customerId(), resolve(ctx.customerId(), a), text(a, "reason")))
                .handler((ctx, a) -> service.requestReplacement(ctx.customerId(), resolve(ctx.customerId(), a), text(a, "reason")))
        );
    }

    private String resolve(String customerId, JsonNode a) {
        return service.resolveCardId(customerId, text(a, "cardId"), text(a, "lastFour"));
    }

    private static String text(JsonNode n, String f) {
        JsonNode v = n.get(f);
        return v == null || v.isNull() ? null : v.asText();
    }
}
