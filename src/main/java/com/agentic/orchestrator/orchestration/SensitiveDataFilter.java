package com.agentic.orchestrator.orchestration;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Last line of defence before text goes to the LLM or into a stored conversation:
 * long digit runs (card or account numbers) are reduced to their last four digits.
 */
public final class SensitiveDataFilter {

    private static final Pattern LONG_NUMBER = Pattern.compile("(?<![\\w.])(?:\\d[ -]?){12,18}\\d(?![\\w])");

    private SensitiveDataFilter() {}

    public static String mask(String text) {
        if (text == null) return null;
        Matcher m = LONG_NUMBER.matcher(text);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String digits = m.group().replaceAll("\\D", "");
            m.appendReplacement(sb, "XXXX" + digits.substring(digits.length() - 4));
        }
        m.appendTail(sb);
        return sb.toString();
    }
}