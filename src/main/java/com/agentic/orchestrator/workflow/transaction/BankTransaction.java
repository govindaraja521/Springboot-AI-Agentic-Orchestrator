package com.agentic.orchestrator.workflow.transaction;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "bank_transactions")
@Getter @Setter @NoArgsConstructor
public class BankTransaction {

    @Id
    private String id;
    private String customerId;
    private String accountId;
    private String cardId;
    private Instant txnDate;
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    private TxnDirection direction;
    private String channel;
    private String category;
    private String merchant;
    private String description;
    @Enumerated(EnumType.STRING)
    private TxnStatus status;
    private String referenceNo;
    @Version
    private long version;
}
