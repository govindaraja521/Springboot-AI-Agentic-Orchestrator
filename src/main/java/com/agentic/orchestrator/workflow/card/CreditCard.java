package com.agentic.orchestrator.workflow.card;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "credit_cards")
@Getter @Setter @NoArgsConstructor
public class CreditCard {

    @Id
    private String id;
    private String customerId;
    private String cardLast4;
    private String network;
    private String productName;
    @Enumerated(EnumType.STRING)
    private CardStatus status;
    private BigDecimal creditLimit;
    private BigDecimal availableCredit;
    private BigDecimal outstandingAmount;
    private BigDecimal minimumDue;
    private int billingCycleDay;
    private LocalDate paymentDueDate;
    private LocalDate issuedOn;
    private int expiryMonth;
    private int expiryYear;
    @Version
    private long version;
}
