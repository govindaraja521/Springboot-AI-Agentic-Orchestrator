package com.agentic.orchestrator.workflow.transaction;

import com.agentic.orchestrator.common.dto.ApiResponse;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    private final TransactionService service;

    public TransactionController(TransactionService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<TxnView>> list(@RequestParam String customerId,
                                           @RequestParam(required = false) Integer limit) {
        return ApiResponse.ok(service.search(customerId, new TxnFilter(null, null, null, null, null, null, null, null, null, null, null, limit)));
    }

    @GetMapping("/failed")
    public ApiResponse<List<TxnView>> failed(@RequestParam String customerId,
                                             @RequestParam(required = false) Integer days,
                                             @RequestParam(required = false) Integer limit) {
        return ApiResponse.ok(service.failed(customerId, days, null, null, limit));
    }

    @GetMapping("/pending")
    public ApiResponse<List<TxnView>> pending(@RequestParam String customerId,
                                              @RequestParam(required = false) Integer limit) {
        return ApiResponse.ok(service.pending(customerId, limit));
    }

    @GetMapping("/search")
    public ApiResponse<List<TxnView>> search(@RequestParam String customerId,
                                             @RequestParam(required = false) String accountId,
                                             @RequestParam(required = false) String cardId,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
                                             @RequestParam(required = false) BigDecimal minAmount,
                                             @RequestParam(required = false) BigDecimal maxAmount,
                                             @RequestParam(required = false) TxnStatus status,
                                             @RequestParam(required = false) String channel,
                                             @RequestParam(required = false) String category,
                                             @RequestParam(required = false) String keyword,
                                             @RequestParam(required = false) Integer limit) {
        return ApiResponse.ok(service.search(customerId, new TxnFilter(accountId, cardId, fromDate, toDate, minAmount,
                maxAmount, status, null, channel, category, keyword, limit)));
    }

    @GetMapping("/{transactionId}")
    public ApiResponse<TxnView> details(@PathVariable String transactionId, @RequestParam String customerId) {
        return ApiResponse.ok(service.details(customerId, transactionId));
    }
}
