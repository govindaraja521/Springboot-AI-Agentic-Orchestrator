package com.agentic.orchestrator.workflow.account;

import com.agentic.orchestrator.common.dto.ApiResponse;
import com.agentic.orchestrator.workflow.account.AccountDtos.*;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService service;

    public AccountController(AccountService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<AccountSummary>> list(@RequestParam String customerId) {
        return ApiResponse.ok(service.list(customerId));
    }

    @GetMapping("/{accountId}")
    public ApiResponse<AccountDetails> details(@PathVariable String accountId, @RequestParam String customerId) {
        return ApiResponse.ok(service.details(customerId, accountId));
    }

    @GetMapping("/{accountId}/balance")
    public ApiResponse<BalanceView> balance(@PathVariable String accountId, @RequestParam String customerId) {
        return ApiResponse.ok(service.balance(customerId, accountId));
    }

    @GetMapping("/{accountId}/limits")
    public ApiResponse<LimitsView> limits(@PathVariable String accountId, @RequestParam String customerId) {
        return ApiResponse.ok(service.limits(customerId, accountId));
    }
}
