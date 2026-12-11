package com.agentic.orchestrator.workflow.account;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public final class AccountDtos {

    private AccountDtos() {}

    public record AccountSummary(String accountId, String accountNumber, AccountType type, AccountStatus status,
                                 String currency, BigDecimal balance, BigDecimal availableBalance) {}

    public record AccountDetails(String accountId, String accountNumber, AccountType type, AccountStatus status,
                                 String currency, BigDecimal balance, BigDecimal availableBalance,
                                 String branch, LocalDate openedOn) {}

    public record BalanceView(String accountId, String accountNumber, String currency, BigDecimal balance,
                              BigDecimal availableBalance, Instant asOf) {}

    public record LimitsView(String accountId, String accountNumber, String currency,
                             BigDecimal dailyTransferLimit, BigDecimal dailyWithdrawalLimit) {}
}
