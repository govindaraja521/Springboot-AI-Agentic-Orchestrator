package com.agentic.orchestrator.orchestration.approval;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ApprovalRequestRepository extends JpaRepository<ApprovalRequest, String> {
    Optional<ApprovalRequest> findByIdAndCustomerId(String id, String customerId);
    List<ApprovalRequest> findByConversationIdAndCustomerIdAndStatusOrderByCreatedAtAsc(String conversationId, String customerId, ApprovalStatus status);
}