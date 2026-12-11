package com.agentic.orchestrator.workflow.card;

import com.agentic.orchestrator.common.exception.DomainException;
import com.agentic.orchestrator.common.util.Masking;
import com.agentic.orchestrator.workflow.card.CardDtos.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Credit Card workflow. Owns credit cards and replacement requests. Card numbers are never stored in full. */
@Service
public class CardService {

    private final CreditCardRepository cards;
    private final CardReplacementRepository replacements;

    public CardService(CreditCardRepository cards, CardReplacementRepository replacements) {
        this.cards = cards;
        this.replacements = replacements;
    }

    @Transactional(readOnly = true)
    public List<CardView> list(String customerId) {
        return cards.findByCustomerIdOrderById(customerId).stream().map(this::view).toList();
    }

    @Transactional(readOnly = true)
    public CardView details(String customerId, String cardId) {
        return view(owned(customerId, cardId));
    }

    @Transactional(readOnly = true)
    public CardSummary summary(String customerId, String cardId) {
        CreditCard c = owned(customerId, cardId);
        BigDecimal util = c.getCreditLimit().signum() == 0 ? BigDecimal.ZERO
                : c.getOutstandingAmount().multiply(BigDecimal.valueOf(100)).divide(c.getCreditLimit(), 1, RoundingMode.HALF_UP);
        return new CardSummary(c.getId(), Masking.card(c.getCardLast4()), c.getStatus(), c.getCreditLimit(),
                c.getAvailableCredit(), c.getOutstandingAmount(), c.getMinimumDue(), c.getBillingCycleDay(),
                c.getPaymentDueDate(), util);
    }

    /** Finds a card by ID or by its last four digits. Asks for more detail when ambiguous. */
    @Transactional(readOnly = true)
    public String resolveCardId(String customerId, String cardId, String lastFour) {
        if (cardId != null && !cardId.isBlank()) return owned(customerId, cardId).getId();
        if (lastFour == null || lastFour.isBlank()) throw new DomainException("Provide the card ID or the last four digits of the card.");
        List<CreditCard> match = cards.findByCustomerIdAndCardLast4(customerId, lastFour.trim());
        if (match.isEmpty()) throw DomainException.notFound("Card ending " + lastFour.trim());
        if (match.size() > 1) throw new DomainException("More than one card ends with " + lastFour.trim() + ". Please give the card ID.");
        return match.get(0).getId();
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewBlock(String customerId, String cardId) {
        CreditCard c = owned(customerId, cardId);
        if (c.getStatus() == CardStatus.BLOCKED) throw DomainException.conflict("The card ending " + c.getCardLast4() + " is already blocked.");
        if (c.getStatus() == CardStatus.EXPIRED) throw DomainException.conflict("The card ending " + c.getCardLast4() + " has expired.");
        return Map.of("action", "Block credit card", "card", Masking.card(c.getCardLast4()), "cardId", c.getId(),
                "currentStatus", c.getStatus(), "newStatus", CardStatus.BLOCKED,
                "effect", "All new purchases and withdrawals on this card will be declined.");
    }

    @Transactional
    public CardView block(String customerId, String cardId) {
        CreditCard c = owned(customerId, cardId);
        if (c.getStatus() == CardStatus.BLOCKED) throw DomainException.conflict("The card ending " + c.getCardLast4() + " is already blocked.");
        if (c.getStatus() == CardStatus.EXPIRED) throw DomainException.conflict("The card ending " + c.getCardLast4() + " has expired.");
        c.setStatus(CardStatus.BLOCKED);
        return view(cards.save(c));
    }

    @Transactional(readOnly = true)
    public Map<String, Object> previewReplacement(String customerId, String cardId, String reason) {
        CreditCard c = owned(customerId, cardId);
        checkNoOpenReplacement(c);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("action", "Request replacement card");
        m.put("card", Masking.card(c.getCardLast4()));
        m.put("cardId", c.getId());
        m.put("reason", reasonOrDefault(reason));
        m.put("effect", "A new card is issued and delivered to the communication address in 5-7 working days.");
        return m;
    }

    @Transactional
    public Map<String, Object> requestReplacement(String customerId, String cardId, String reason) {
        CreditCard c = owned(customerId, cardId);
        checkNoOpenReplacement(c);
        CardReplacementRequest r = new CardReplacementRequest();
        r.setId("REPL-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
        r.setCardId(c.getId());
        r.setCustomerId(customerId);
        r.setReason(reasonOrDefault(reason));
        r.setStatus("REQUESTED");
        r.setRequestedAt(Instant.now());
        replacements.save(r);
        return Map.of("requestId", r.getId(), "cardId", c.getId(), "card", Masking.card(c.getCardLast4()),
                "status", r.getStatus());
    }

    private void checkNoOpenReplacement(CreditCard c) {
        if (replacements.findFirstByCardIdAndStatus(c.getId(), "REQUESTED").isPresent()) {
            throw DomainException.conflict("A replacement for the card ending " + c.getCardLast4() + " is already in progress.");
        }
    }

    private static String reasonOrDefault(String reason) {
        return reason == null || reason.isBlank() ? "Customer requested replacement" : reason.trim();
    }

    private CreditCard owned(String customerId, String cardId) {
        return cards.findByIdAndCustomerId(cardId, customerId)
                .orElseThrow(() -> DomainException.notFound("Card " + cardId));
    }

    private CardView view(CreditCard c) {
        return new CardView(c.getId(), Masking.card(c.getCardLast4()), c.getNetwork(), c.getProductName(), c.getStatus(),
                c.getCreditLimit(), c.getAvailableCredit(), c.getOutstandingAmount(),
                String.format("%02d/%d", c.getExpiryMonth(), c.getExpiryYear()));
    }
}
