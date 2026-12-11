package com.agentic.orchestrator.workflow.profile;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CustomerContactRepository extends JpaRepository<CustomerContact, String> {
    Optional<CustomerContact> findByCustomerId(String customerId);
}
