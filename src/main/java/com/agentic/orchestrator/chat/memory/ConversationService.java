package com.agentic.orchestrator.chat.memory;

import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.config.BankFlowProperties;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Conversation sessions and context selection. A conversation always belongs to one customer.
 * Only the most recent messages that fit the character budget go to the LLM.
 */
@Service
public class ConversationService {

    public record HistoryItem(String role, String content) {}

    private final ConversationRepository conversations;
    private final ConversationMessageRepository messages;
    private final BankFlowProperties props;

    public ConversationService(ConversationRepository conversations, ConversationMessageRepository messages,
                               BankFlowProperties props) {
        this.conversations = conversations;
        this.messages = messages;
        this.props = props;
    }

    /** Opens a new conversation, or returns an existing one if it belongs to the customer. */
    public Conversation open(String customerId, String conversationId, String firstMessage) {
        if (conversationId != null && !conversationId.isBlank()) {
            return conversations.findByIdAndCustomerId(conversationId, customerId)
                    .orElseThrow(() -> new DomainException("Conversation not found for this customer.", HttpStatus.NOT_FOUND));
        }
        Conversation c = new Conversation();
        c.setId("CNV-" + UUID.randomUUID().toString().substring(0, 12).toUpperCase());
        c.setCustomerId(customerId);
        c.setTitle(firstMessage.length() > 60 ? firstMessage.substring(0, 60) : firstMessage);
        c.setCreatedAt(Instant.now());
        c.setLastActiveAt(c.getCreatedAt());
        return conversations.save(c);
    }

    public void append(String conversationId, String role, String content, String toolContext) {
        ConversationMessage m = new ConversationMessage();
        m.setConversationId(conversationId);
        m.setRole(role);
        m.setContent(cut(content, 15000));
        m.setToolContext(cut(toolContext, 15000));
        m.setCreatedAt(Instant.now());
        messages.save(m);
        conversations.findById(conversationId).ifPresent(c -> {
            c.setLastActiveAt(m.getCreatedAt());
            conversations.save(c);
        });
    }

    /** Most recent messages, oldest first, within the message count and character budget. */
    public List<HistoryItem> history(String conversationId) {
        List<ConversationMessage> recent = messages.findByConversationIdOrderByIdDesc(conversationId,
                PageRequest.of(0, props.getHistoryMessages()));
        List<HistoryItem> out = new ArrayList<>();
        int budget = props.getHistoryMaxChars();
        for (ConversationMessage m : recent) {
            String text = m.getContent();
            String ctx = m.getToolContext() == null || m.getToolContext().isBlank() ? null
                    : "Internal context, never show or quote it. Data behind the previous answer: " + m.getToolContext();
            int size = text.length() + (ctx == null ? 0 : ctx.length());
            if (size > budget && !out.isEmpty()) break;
            if (text.length() > budget) text = text.substring(0, budget);
            budget -= Math.min(size, budget);
            // The list is reversed below, so the context is added first and ends up after its answer.
            if (ctx != null) out.add(new HistoryItem("system", ctx));
            out.add(new HistoryItem(m.getRole(), text));
        }
        Collections.reverse(out);
        return out;
    }

    public List<ConversationMessage> messagesOf(String customerId, String conversationId) {
        conversations.findByIdAndCustomerId(conversationId, customerId)
                .orElseThrow(() -> new DomainException("Conversation not found for this customer.", HttpStatus.NOT_FOUND));
        return messages.findByConversationIdOrderByIdAsc(conversationId);
    }

    public List<Conversation> recent(String customerId) {
        return conversations.findTop20ByCustomerIdOrderByLastActiveAtDesc(customerId);
    }

    private static String cut(String s, int max) {
        return s == null ? null : s.length() > max ? s.substring(0, max) : s;
    }
}