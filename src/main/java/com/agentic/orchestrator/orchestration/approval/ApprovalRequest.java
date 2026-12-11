package com.agentic.orchestrator.orchestration.approval;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "approval_requests")
@Getter @Setter @NoArgsConstructor
public class ApprovalRequest {

    @Id
    private String id;
    private String customerId;
    private String conversationId;
    private String toolName;
    private String arguments;
    private String preview;
    @Enumerated(EnumType.STRING)
    private ApprovalStatus status;
    private String result;
    private Instant createdAt;
    private Instant decidedAt;
    private Instant expiresAt;
    @Version
    private long version;
}