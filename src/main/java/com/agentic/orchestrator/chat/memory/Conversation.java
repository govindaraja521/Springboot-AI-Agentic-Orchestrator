package com.agentic.orchestrator.chat.memory;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "conversations")
@Getter @Setter @NoArgsConstructor
public class Conversation {

    @Id
    private String id;
    private String customerId;
    private String title;
    private Instant createdAt;
    private Instant lastActiveAt;
}