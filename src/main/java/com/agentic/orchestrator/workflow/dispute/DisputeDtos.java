package com.agentic.orchestrator.workflow.dispute;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public final class DisputeDtos {

    private DisputeDtos() {}

    public record DisputeView(String disputeId, String transactionId, String merchant, BigDecimal amount,
                              String reasonCode, String description, DisputeStatus status, String resolution,
                              Instant createdAt, Instant updatedAt, List<DocumentView> documents) {}

    public record DocumentView(String documentId, String fileName, String note, Instant addedAt) {}
}
