package com.agentic.orchestrator.workflow.account;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "bank_accounts")
@Getter @Setter @NoArgsConstructor
public class BankAccount {

    @Id
    private String id;
    private String customerId;
    private String accountNumberMasked;
    @Enumerated(EnumType.STRING)
    private AccountType accountType;
    @Enumerated(EnumType.STRING)
    private AccountStatus status;
    private String currency;
    private BigDecimal balance;
    private BigDecimal availableBalance;
    private BigDecimal dailyTransferLimit;
    private BigDecimal dailyWithdrawalLimit;
    private String branch;
    private LocalDate openedOn;
    @Version
    private long version;
}
