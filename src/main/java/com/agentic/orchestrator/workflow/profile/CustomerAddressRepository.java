package com.agentic.orchestrator.workflow.profile;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CustomerAddressRepository extends JpaRepository<CustomerAddress, String> {
    List<CustomerAddress> findByCustomerId(String customerId);
    Optional<CustomerAddress> findByCustomerIdAndAddressType(String customerId, AddressType type);
}
