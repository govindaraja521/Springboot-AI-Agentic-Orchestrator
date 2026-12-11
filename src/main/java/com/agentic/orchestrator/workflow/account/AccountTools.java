package com.agentic.orchestrator.workflow.account;

import com.agentic.orchestrator.tools.Schema;
import com.agentic.orchestrator.tools.SimpleTool;
import com.agentic.orchestrator.tools.ToolDefinition;
import com.agentic.orchestrator.tools.ToolProvider;
import org.springframework.stereotype.Component;

import java.util.List;

/** Tools exposed by the Account Management workflow. */
@Component
public class AccountTools implements ToolProvider {

    private static final String DOMAIN = "accounts";
    private final AccountService service;

    public AccountTools(AccountService service) {
        this.service = service;
    }

    @Override
    public List<ToolDefinition> tools() {
        Schema byAccount = Schema.object().string("accountId", "Account ID, for example ACC-1001. Use getCustomerAccounts to find it.", true);
        return List.of(
            SimpleTool.read("getCustomerAccounts", DOMAIN,
                    "List all of the customer's bank accounts with masked numbers, type, status, balance and available balance.")
                .handler((ctx, a) -> service.list(ctx.customerId())),

            SimpleTool.read("getAccountDetails", DOMAIN,
                    "Get details of one bank account: type, status, branch, opening date, balance.")
                .params(byAccount)
                .handler((ctx, a) -> service.details(ctx.customerId(), a.get("accountId").asText())),

            SimpleTool.read("getAccountBalance", DOMAIN, "Get the current and available balance of one bank account.")
                .params(byAccount)
                .handler((ctx, a) -> service.balance(ctx.customerId(), a.get("accountId").asText())),

            SimpleTool.read("getAccountLimits", DOMAIN, "Get the daily transfer and withdrawal limits of one bank account.")
                .params(byAccount)
                .handler((ctx, a) -> service.limits(ctx.customerId(), a.get("accountId").asText()))
        );
    }
}
