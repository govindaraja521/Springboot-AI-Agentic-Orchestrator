package com.agentic.orchestrator.orchestration.approval;

import com.agentic.orchestrator.config.BankFlowProperties;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Stores write actions that wait for the customer's confirmation. Nothing here executes a tool.
 */
@Service
public class ApprovalService {

    private final ApprovalRequestRepository repo;
    private final BankFlowProperties props;

    public ApprovalService(ApprovalRequestRepository repo, BankFlowProperties props) {
        this.repo = repo;
        this.props = props;
    }

    /** Creates a pending approval and cancels an older pending one for the same tool in the conversation. */
    @Transactional
    public ApprovalRequest create(String customerId, String conversationId, String toolName, String arguments, String preview) {
        for (ApprovalRequest old : pending(customerId, conversationId)) {
            if (old.getToolName().equals(toolName)) {
                old.setStatus(ApprovalStatus.CANCELLED);
                old.setDecidedAt(Instant.now());
                repo.save(old);
            }
        }
        ApprovalRequest a = new ApprovalRequest();
        a.setId("APR-" + UUID.randomUUID().toString().substring(0, 10).toUpperCase());
        a.setCustomerId(customerId);
        a.setConversationId(conversationId);
        a.setToolName(toolName);
        a.setArguments(arguments);
        a.setPreview(preview);
        a.setStatus(ApprovalStatus.PENDING);
        a.setCreatedAt(Instant.now());
        a.setExpiresAt(a.getCreatedAt().plus(props.getApprovalTtlMinutes(), ChronoUnit.MINUTES));
        return repo.save(a);
    }

    /** Pending, not yet expired approvals of a conversation. Expired ones are marked as such. */
    @Transactional
    public List<ApprovalRequest> pending(String customerId, String conversationId) {
        List<ApprovalRequest> list = repo.findByConversationIdAndCustomerIdAndStatusOrderByCreatedAtAsc(
                conversationId, customerId, ApprovalStatus.PENDING);
        Instant now = Instant.now();
        return list.stream().filter(a -> {
            if (a.getExpiresAt().isBefore(now)) {
                a.setStatus(ApprovalStatus.EXPIRED);
                a.setDecidedAt(now);
                repo.save(a);
                return false;
            }
            return true;
        }).toList();
    }

    public ApprovalRequest find(String approvalId, String customerId) {
        return repo.findByIdAndCustomerId(approvalId, customerId).orElse(null);
    }

    /** Moves PENDING to a final state. Returns false if someone else decided first. */
    @Transactional
    public boolean decide(String approvalId, String customerId, ApprovalStatus status, String result) {
        ApprovalRequest a = repo.findByIdAndCustomerId(approvalId, customerId).orElse(null);
        if (a == null || a.getStatus() != ApprovalStatus.PENDING) return false;
        a.setStatus(status);
        a.setResult(result == null ? null : result.length() > 4000 ? result.substring(0, 4000) : result);
        a.setDecidedAt(Instant.now());
        try {
            repo.saveAndFlush(a);
            return true;
        } catch (org.springframework.orm.ObjectOptimisticLockingFailureException e) {
            return false;
        }
    }

    /** Stores the outcome of a confirmed approval. FAILED when the action could not be completed. */
    @Transactional
    public void recordResult(String approvalId, String customerId, ApprovalStatus status, String result) {
        repo.findByIdAndCustomerId(approvalId, customerId).ifPresent(a -> {
            a.setStatus(status);
            a.setResult(result == null ? null : result.length() > 4000 ? result.substring(0, 4000) : result);
            repo.save(a);
        });
    }
}