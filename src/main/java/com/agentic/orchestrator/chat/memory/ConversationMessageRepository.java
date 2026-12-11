package com.agentic.orchestrator.chat.memory;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ConversationMessageRepository extends JpaRepository<ConversationMessage, Long> {
    List<ConversationMessage> findByConversationIdOrderByIdDesc(String conversationId, Pageable page);
    List<ConversationMessage> findByConversationIdOrderByIdAsc(String conversationId);
}