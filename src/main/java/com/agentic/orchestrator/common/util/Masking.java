package com.agentic.orchestrator.common.util;

/**
 * Masks sensitive values before they leave a domain module.
 */
public final class Masking {

    private Masking() {}

    public static String last4(String value) {
        if (value == null) return null;
        String digits = value.replaceAll("\\D", "");
        return digits.length() <= 4 ? digits : digits.substring(digits.length() - 4);
    }

    public static String account(String maskedOrFull) {
        String l4 = last4(maskedOrFull);
        return l4 == null ? null : "XXXXXX" + l4;
    }

    public static String card(String last4) {
        return "XXXX XXXX XXXX " + last4;
    }

    public static String mobile(String mobile) {
        if (mobile == null) return null;
        String l4 = last4(mobile);
        return "XXXXXX" + l4;
    }

    public static String email(String email) {
        if (email == null) return null;
        int at = email.indexOf('@');
        if (at <= 1) return email;
        return email.charAt(0) + "***" + email.substring(at);
    }
}
