package com.agentic.orchestrator.workflow.dispute;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "disputes")
@Getter @Setter @NoArgsConstructor
public class Dispute {

    @Id
    private String id;
    private String customerId;
    private String transactionId;
    private String reasonCode;
    private String description;
    @Enumerated(EnumType.STRING)
    private DisputeStatus status;
    private String resolution;
    private Instant createdAt;
    private Instant updatedAt;
    @Version
    private long version;
}
