package com.agentic.orchestrator.orchestration;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class SensitiveDataFilterTest {

    @Test
    void masksLongNumbersToLastFourDigits() {
        assertEquals("Block XXXX3456 please", SensitiveDataFilter.mask("Block 4111 1111 1111 3456 please"));
        assertEquals("card XXXX1111", SensitiveDataFilter.mask("card 4111111111111111"));
    }

    @Test
    void keepsShortNumbersAndIds() {
        String s = "Pay 5000 for TXN-100001 on 2026-01-15, card ending 1234";
        assertEquals(s, SensitiveDataFilter.mask(s));
        assertFalse(SensitiveDataFilter.mask("ref 1234567890123").contains("123456789012"));
    }
}