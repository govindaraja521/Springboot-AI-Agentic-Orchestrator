package com.agentic.orchestrator.workflow.payment;

import com.agentic.orchestrator.tools.Schema;
import com.agentic.orchestrator.tools.SimpleTool;
import com.agentic.orchestrator.tools.ToolDefinition;
import com.agentic.orchestrator.tools.ToolProvider;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Tools exposed by the Payment and Refund workflow. */
@Component
public class PaymentTools implements ToolProvider {

    private static final String DOMAIN = "payments";
    private final PaymentService service;

    public PaymentTools(PaymentService service) {
        this.service = service;
    }

    @Override
    public List<ToolDefinition> tools() {
        return List.of(
            SimpleTool.read("getFailedPaymentDetails", DOMAIN,
                    "List failed payments with the failure code, failure reason, reversal status and suggested next step. Use it to explain why a payment failed.")
                .params(Schema.object()
                        .integer("days", "Look back this many days, default 90.", false)
                        .integer("limit", "Maximum rows, default 20.", false))
                .handler((ctx, a) -> service.failedPayments(ctx.customerId(), integer(a, "days"), integer(a, "limit"))),

            SimpleTool.read("getPaymentDetails", DOMAIN,
                    "Get one payment, by payment ID or by the ID of its transaction: status, failure reason and reversal status.")
                .params(Schema.object()
                        .string("paymentId", "Payment ID, for example PAY-100001.", false)
                        .string("transactionId", "Transaction ID of the payment.", false))
                .handler((ctx, a) -> service.payment(ctx.customerId(), text(a, "paymentId"), text(a, "transactionId"))),

            SimpleTool.read("getRefundStatus", DOMAIN,
                    "For each given transaction ID, return the payment status, reversal status and refund record already correlated, with an outcome such as REFUNDED, REFUND_IN_PROGRESS, AUTO_REVERSED, REVERSAL_PENDING or NOT_REFUNDED. Use it to find failed transactions that were not refunded.")
                .params(Schema.object().stringArray("transactionIds", "Transaction IDs to check, for example the IDs returned by getFailedTransactions.", true))
                .handler((ctx, a) -> service.refundStatus(ctx.customerId(), strings(a, "transactionIds"))),

            SimpleTool.read("listRefunds", DOMAIN, "List the customer's refund requests, optionally filtered by status.")
                .params(Schema.object().enumeration("status", "Refund status.", false, "REQUESTED", "APPROVED", "COMPLETED", "REJECTED"))
                .handler((ctx, a) -> service.refunds(ctx.customerId(),
                        text(a, "status") == null ? null : RefundStatus.valueOf(text(a, "status")))),

            SimpleTool.read("getRefundDetails", DOMAIN, "Get one refund request by its ID.")
                .params(Schema.object().string("refundId", "Refund ID, for example RFD-1A2B3C4D.", true))
                .handler((ctx, a) -> service.refund(ctx.customerId(), a.get("refundId").asText())),

            SimpleTool.write("createRefundRequest", DOMAIN,
                    "Raise a refund request for a failed debit transaction whose amount was not reversed. The bank reviews it before any credit.")
                .params(Schema.object()
                        .string("transactionId", "ID of the failed transaction.", true)
                        .string("reason", "Reason given by the customer, if any.", false))
                .preview((ctx, a) -> service.previewRefund(ctx.customerId(), text(a, "transactionId"), text(a, "reason")))
                .handler((ctx, a) -> service.createRefund(ctx.customerId(), text(a, "transactionId"), text(a, "reason")))
        );
    }

    private static String text(JsonNode n, String f) {
        JsonNode v = n.get(f);
        return v == null || v.isNull() ? null : v.asText();
    }

    private static Integer integer(JsonNode n, String f) {
        JsonNode v = n.get(f);
        return v == null || v.isNull() ? null : v.asInt();
    }

    private static List<String> strings(JsonNode n, String f) {
        List<String> out = new ArrayList<>();
        JsonNode arr = n.get(f);
        if (arr != null) arr.forEach(x -> out.add(x.asText()));
        return out;
    }
}
