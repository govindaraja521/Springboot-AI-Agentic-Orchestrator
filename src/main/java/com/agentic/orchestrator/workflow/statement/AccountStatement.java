package com.agentic.orchestrator.workflow.statement;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "account_statements")
@Getter @Setter @NoArgsConstructor
public class AccountStatement {

    @Id
    private String id;
    private String customerId;
    @Enumerated(EnumType.STRING)
    private StatementType statementType;
    private String accountId;
    private String cardId;
    private LocalDate periodStart;
    private LocalDate periodEnd;
    private BigDecimal openingBalance;
    private BigDecimal closingBalance;
    private BigDecimal totalDebits;
    private BigDecimal totalCredits;
    private Instant generatedAt;
}
