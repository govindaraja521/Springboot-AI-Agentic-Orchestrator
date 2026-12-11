package com.agentic.orchestrator.workflow.profile;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "profile_change_history")
@Getter @Setter @NoArgsConstructor
public class ProfileChangeHistory {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String customerId;
    private String changeType;
    private String oldValue;
    private String newValue;
    private Instant changedAt;
}
