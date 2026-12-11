package com.agentic.orchestrator.common.state;

import java.time.Duration;
import java.util.Optional;

/**
 * Short-lived key/value state with a TTL: execution status, idempotency keys, conversation state.
 * Backed by Redis when bankflow.redis.enabled=true, otherwise by memory.
 */
public interface KeyValueStore {

    void put(String key, String value, Duration ttl);

    Optional<String> get(String key);

    /** Stores the value only if the key is absent. Returns true when stored. */
    boolean putIfAbsent(String key, String value, Duration ttl);

    void delete(String key);
}
