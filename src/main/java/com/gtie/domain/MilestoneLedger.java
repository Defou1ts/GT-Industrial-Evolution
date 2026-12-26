package com.gtie.domain;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Server-side, owner-scoped quest evidence. No client or BQ integration yet.
 * Observations store a high-water mark, not accumulated samples. Completion
 * events count unique operation IDs; their evidence IDs must be stable across retries.
 * The world adapter must persist this ledger and validate event provenance.
 */
public final class MilestoneLedger {

    private final UUID owner;
    private final Map<String, Long> observed = new HashMap<>();
    private final Map<String, Set<UUID>> completed = new HashMap<>();
    private final Set<String> allowed;

    public MilestoneLedger(UUID owner, Set<String> allowed) {
        this.owner = Objects.requireNonNull(owner);
        this.allowed = Collections.unmodifiableSet(new HashSet<>(allowed));
        if (this.allowed.contains(null)) throw new IllegalArgumentException("Null milestone");
    }

    private void check(UUID scope, String key) {
        if (!owner.equals(scope)) throw new SecurityException("Wrong owner scope");
        if (!allowed.contains(key)) throw new IllegalArgumentException("Unknown milestone");
    }

    public void observe(UUID scope, String key, long simultaneousCount) {
        check(scope, key);
        if (simultaneousCount < 0) throw new IllegalArgumentException("Negative count");
        observed.merge(key, simultaneousCount, Math::max);
    }

    public boolean recordCompletion(UUID scope, String key, UUID operationId) {
        check(scope, key);
        Objects.requireNonNull(operationId);
        return completed.computeIfAbsent(key, k -> new HashSet<>())
            .add(operationId);
    }

    public long observedCount(UUID scope, String key) {
        check(scope, key);
        return observed.getOrDefault(key, 0L);
    }

    public long completedCount(UUID scope, String key) {
        check(scope, key);
        return completed.getOrDefault(key, Collections.emptySet())
            .size();
    }
}
