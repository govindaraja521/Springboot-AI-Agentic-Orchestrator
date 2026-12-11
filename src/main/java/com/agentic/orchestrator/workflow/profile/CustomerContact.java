package com.agentic.orchestrator.workflow.profile;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "customer_contacts")
@Getter @Setter @NoArgsConstructor
public class CustomerContact {

    @Id
    private String id;
    private String customerId;
    private String email;
    private String mobile;
    private Instant updatedAt;
    @Version
    private long version;
}
