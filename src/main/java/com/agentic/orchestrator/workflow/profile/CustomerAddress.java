package com.agentic.orchestrator.workflow.profile;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "customer_addresses")
@Getter @Setter @NoArgsConstructor
public class CustomerAddress {

    @Id
    private String id;
    private String customerId;
    @Enumerated(EnumType.STRING)
    private AddressType addressType;
    private String line1;
    private String line2;
    private String city;
    private String state;
    private String postalCode;
    private String country;
    private Instant updatedAt;
    @Version
    private long version;
}
