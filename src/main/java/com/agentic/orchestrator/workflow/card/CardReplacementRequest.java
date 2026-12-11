package com.agentic.orchestrator.workflow.card;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "card_replacement_requests")
@Getter @Setter @NoArgsConstructor
public class CardReplacementRequest {

    @Id
    private String id;
    private String cardId;
    private String customerId;
    private String reason;
    private String status;
    private Instant requestedAt;
}
