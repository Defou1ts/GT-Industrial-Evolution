package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ToLongFunction;

/** One review in target order. Only whole, eligible rows count against the same stock. */
final class StockBudget<K> {

    static final class Shortage<K> {

        final K key;
        final long missing;
        final boolean shared;

        Shortage(K key, long missing, boolean shared) {
            this.key = key;
            this.missing = missing;
            this.shared = shared;
        }
    }

    private final Map<K, Long> used = new HashMap<>();
    private final Map<K, Long> shortAt = new HashMap<>();

    // Independent simulations can have different start times. Conflicting observations require a fresh review.
    private boolean inconsistent;

    void watchShortage(K key, long held) {
        Long prior = shortAt.putIfAbsent(key, held);
        if (prior != null && prior != held) inconsistent = true;
    }

    Shortage<K> include(Map<K, Long> cost, ToLongFunction<K> stock) {
        for (Map.Entry<K, Long> input : cost.entrySet()) {
            K key = input.getKey();
            long held = stock.applyAsLong(key);
            long prior = used.getOrDefault(key, 0L);
            if (held < prior || input.getValue() <= 0) throw new IllegalStateException("Invalid ME input balance");
            // Subtract first. The sum of two requests may exceed Long.MAX_VALUE.
            long left = held - prior;
            if (input.getValue() > left) {
                watchShortage(key, held);
                return new Shortage<>(key, input.getValue() - left, prior > 0);
            }
        }
        cost.forEach((key, units) -> used.merge(key, units, Long::sum));
        return null;
    }

    boolean valid(ToLongFunction<K> stock) {
        if (inconsistent) return false;
        for (Map.Entry<K, Long> input : used.entrySet())
            if (stock.applyAsLong(input.getKey()) < input.getValue()) return false;
        // A top-up can change the set of rows the player meant to approve.
        for (Map.Entry<K, Long> input : shortAt.entrySet())
            if (stock.applyAsLong(input.getKey()) != input.getValue()) return false;
        return true;
    }
}
