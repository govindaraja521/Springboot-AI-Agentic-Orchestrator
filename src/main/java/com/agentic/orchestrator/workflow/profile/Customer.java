package com.agentic.orchestrator.workflow.profile;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "customers")
@Getter @Setter @NoArgsConstructor
public class Customer {

    @Id
    private String id;
    private String fullName;
    private LocalDate dateOfBirth;
    @Enumerated(EnumType.STRING)
    private KycStatus kycStatus;
    private Instant kycVerifiedAt;
    private String segment;
    private String preferredLanguage;
    private boolean notifyEmail;
    private boolean notifySms;
    private String statementDelivery;
    private Instant createdAt;
    @Version
    private long version;
}
