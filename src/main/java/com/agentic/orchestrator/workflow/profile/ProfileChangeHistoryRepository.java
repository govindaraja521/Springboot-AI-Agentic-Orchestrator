package com.agentic.orchestrator.workflow.profile;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProfileChangeHistoryRepository extends JpaRepository<ProfileChangeHistory, Long> {
    List<ProfileChangeHistory> findTop10ByCustomerIdOrderByChangedAtDesc(String customerId);
}
