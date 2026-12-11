package com.agentic.orchestrator.common;

import java.util.List;

/** What the chat layer needs to know about customers, without depending on the profile module. */
public interface CustomerDirectory {

    record CustomerSummary(String customerId, String name) {}

    boolean exists(String customerId);

    List<CustomerSummary> all();
}