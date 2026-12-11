package com.agentic.orchestrator.workflow.dispute;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface DisputeDocumentRepository extends JpaRepository<DisputeDocument, String> {
    List<DisputeDocument> findByDisputeIdOrderByAddedAt(String disputeId);
}
