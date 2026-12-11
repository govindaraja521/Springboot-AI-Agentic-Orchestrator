package com.agentic.orchestrator.workflow.payment;

import com.agentic.orchestrator.common.dto.ApiResponse;
import com.agentic.orchestrator.workflow.payment.PaymentDtos.*;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @GetMapping("/payments")
    public ApiResponse<List<PaymentView>> failedPayments(@RequestParam String customerId,
                                                         @RequestParam(required = false) Integer days,
                                                         @RequestParam(required = false) Integer limit) {
        return ApiResponse.ok(service.failedPayments(customerId, days, limit));
    }

    @GetMapping("/payments/{paymentId}")
    public ApiResponse<PaymentView> payment(@PathVariable String paymentId, @RequestParam String customerId) {
        return ApiResponse.ok(service.payment(customerId, paymentId, null));
    }

    @GetMapping("/refunds")
    public ApiResponse<List<RefundView>> refunds(@RequestParam String customerId,
                                                 @RequestParam(required = false) RefundStatus status) {
        return ApiResponse.ok(service.refunds(customerId, status));
    }

    @GetMapping("/refunds/{refundId}")
    public ApiResponse<RefundView> refund(@PathVariable String refundId, @RequestParam String customerId) {
        return ApiResponse.ok(service.refund(customerId, refundId));
    }

    public record RefundRequestBody(String customerId, String transactionId, String reason) {}

    @PostMapping("/refunds")
    public ApiResponse<Map<String, Object>> create(@RequestBody RefundRequestBody body) {
        return ApiResponse.ok(service.createRefund(body.customerId(), body.transactionId(), body.reason()));
    }

    /** Bank-side simulation (POC): moves a refund to APPROVED, COMPLETED or REJECTED. */
    @PostMapping("/admin/refunds/{refundId}/status")
    public ApiResponse<RefundView> adminUpdate(@PathVariable String refundId, @RequestParam RefundStatus status) {
        return ApiResponse.ok(service.updateRefundStatus(refundId, status));
    }
}
