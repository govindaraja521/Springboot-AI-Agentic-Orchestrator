package com.agentic.orchestrator.workflow.account;

import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.common.util.Masking;
import com.agentic.orchestrator.workflow.account.AccountDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** Account Management workflow. Owns bank accounts. */
@Service
@Transactional(readOnly = true)
public class AccountService {

    private final BankAccountRepository accounts;

    public AccountService(BankAccountRepository accounts) {
        this.accounts = accounts;
    }

    public List<AccountSummary> list(String customerId) {
        return accounts.findByCustomerIdOrderById(customerId).stream()
                .map(a -> new AccountSummary(a.getId(), Masking.account(a.getAccountNumberMasked()), a.getAccountType(),
                        a.getStatus(), a.getCurrency(), a.getBalance(), a.getAvailableBalance()))
                .toList();
    }

    public AccountDetails details(String customerId, String accountId) {
        BankAccount a = owned(customerId, accountId);
        return new AccountDetails(a.getId(), Masking.account(a.getAccountNumberMasked()), a.getAccountType(), a.getStatus(),
                a.getCurrency(), a.getBalance(), a.getAvailableBalance(), a.getBranch(), a.getOpenedOn());
    }

    public BalanceView balance(String customerId, String accountId) {
        BankAccount a = owned(customerId, accountId);
        return new BalanceView(a.getId(), Masking.account(a.getAccountNumberMasked()), a.getCurrency(),
                a.getBalance(), a.getAvailableBalance(), Instant.now());
    }

    public LimitsView limits(String customerId, String accountId) {
        BankAccount a = owned(customerId, accountId);
        return new LimitsView(a.getId(), Masking.account(a.getAccountNumberMasked()), a.getCurrency(),
                a.getDailyTransferLimit(), a.getDailyWithdrawalLimit());
    }

    private BankAccount owned(String customerId, String accountId) {
        return accounts.findByIdAndCustomerId(accountId, customerId)
                .orElseThrow(() -> DomainException.notFound("Account " + accountId));
    }
}
