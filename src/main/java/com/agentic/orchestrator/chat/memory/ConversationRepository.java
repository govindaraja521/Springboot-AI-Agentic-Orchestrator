package com.agentic.orchestrator.chat.memory;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ConversationRepository extends JpaRepository<Conversation, String> {
    Optional<Conversation> findByIdAndCustomerId(String id, String customerId);
    List<Conversation> findTop20ByCustomerIdOrderByLastActiveAtDesc(String customerId);
}