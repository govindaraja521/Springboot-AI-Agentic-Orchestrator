package com.agentic.orchestrator.common.state;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Component
@ConditionalOnProperty(name = "bankflow.redis.enabled", havingValue = "false", matchIfMissing = true)
public class InMemoryKeyValueStore implements KeyValueStore {

    private record Entry(String value, Instant expiresAt) {}

    private final ConcurrentHashMap<String, Entry> map = new ConcurrentHashMap<>();

    @Override
    public void put(String key, String value, Duration ttl) {
        map.put(key, new Entry(value, Instant.now().plus(ttl)));
    }

    @Override
    public Optional<String> get(String key) {
        Entry e = map.get(key);
        if (e == null) return Optional.empty();
        if (e.expiresAt().isBefore(Instant.now())) {
            map.remove(key, e);
            return Optional.empty();
        }
        return Optional.of(e.value());
    }

    @Override
    public boolean putIfAbsent(String key, String value, Duration ttl) {
        Instant now = Instant.now();
        Entry fresh = new Entry(value, now.plus(ttl));
        Entry prev = map.compute(key, (k, old) -> old == null || old.expiresAt().isBefore(now) ? fresh : old);
        return prev == fresh;
    }

    @Override
    public void delete(String key) {
        map.remove(key);
    }
}
