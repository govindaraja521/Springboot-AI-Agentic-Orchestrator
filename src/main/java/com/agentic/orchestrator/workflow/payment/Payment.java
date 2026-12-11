package com.agentic.orchestrator.workflow.payment;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "payments")
@Getter @Setter @NoArgsConstructor
public class Payment {

    @Id
    private String id;
    private String transactionId;
    private String customerId;
    private String method;
    @Enumerated(EnumType.STRING)
    private PaymentStatus status;
    private String failureCode;
    private String failureReason;
    @Enumerated(EnumType.STRING)
    private ReversalStatus reversalStatus;
    private Instant createdAt;
    @Version
    private long version;
}
