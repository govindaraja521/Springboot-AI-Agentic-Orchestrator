package com.agentic.orchestrator.workflow.dispute;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "dispute_documents")
@Getter @Setter @NoArgsConstructor
public class DisputeDocument {

    @Id
    private String id;
    private String disputeId;
    private String fileName;
    private String note;
    private Instant addedAt;
}
