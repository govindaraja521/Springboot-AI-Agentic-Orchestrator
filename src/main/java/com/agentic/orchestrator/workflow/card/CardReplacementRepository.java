package com.agentic.orchestrator.workflow.card;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface CardReplacementRepository extends JpaRepository<CardReplacementRequest, String> {
    Optional<CardReplacementRequest> findFirstByCardIdAndStatus(String cardId, String status);
}
