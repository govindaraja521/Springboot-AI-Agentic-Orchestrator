package com.agentic.orchestrator.workflow.payment;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "refunds")
@Getter @Setter @NoArgsConstructor
public class Refund {

    @Id
    private String id;
    private String transactionId;
    private String customerId;
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    private RefundStatus status;
    private String reason;
    private String idempotencyKey;
    private Instant requestedAt;
    private Instant completedAt;
    @Version
    private long version;
}
