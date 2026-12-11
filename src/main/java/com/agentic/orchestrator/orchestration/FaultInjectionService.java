package com.agentic.orchestrator.orchestration;

import com.agentic.orchestrator.common.exception.ServiceUnavailableException;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lets a demo switch a domain workflow into a timing-out state to show partial results.
 */
@Service
public class FaultInjectionService {

    private final Set<String> failing = ConcurrentHashMap.newKeySet();

    public void set(String domain, boolean enabled) {
        if (enabled) failing.add(domain); else failing.remove(domain);
    }

    public Set<String> active() {
        return Set.copyOf(failing);
    }

    public void check(String domain) {
        if (failing.contains(domain)) {
            throw new ServiceUnavailableException("The " + domain + " service timed out (simulated)");
        }
    }
}