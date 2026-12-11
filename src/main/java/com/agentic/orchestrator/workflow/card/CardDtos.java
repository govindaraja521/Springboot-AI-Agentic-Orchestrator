package com.agentic.orchestrator.workflow.card;

import java.math.BigDecimal;
import java.time.LocalDate;

public final class CardDtos {

    private CardDtos() {}

    public record CardView(String cardId, String cardNumber, String network, String productName, CardStatus status,
                           BigDecimal creditLimit, BigDecimal availableCredit, BigDecimal outstandingAmount,
                           String expiry) {}

    public record CardSummary(String cardId, String cardNumber, CardStatus status, BigDecimal creditLimit,
                              BigDecimal availableCredit, BigDecimal outstandingAmount, BigDecimal minimumDue,
                              int billingCycleDay, LocalDate paymentDueDate, BigDecimal utilizationPercent) {}
}
