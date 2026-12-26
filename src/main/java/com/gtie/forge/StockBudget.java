package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ToLongFunction;

/** One review in target order. Only whole, eligible rows count against the same stock. */
final class StockBudget<K> {

    static final class Shortage<K> {

        final K key;
        private final long required;

        private Shortage(K key, long required) {
            this.key = key;
            this.required = required;
        }
    }

    private final Map<K, Long> used = new HashMap<>();
    private final Map<K, Long> shortAt = new HashMap<>();

    // Independent simulations can have different start times. Conflicting observations require a fresh review.
    private boolean inconsistent;

    Shortage<K> shortage(K key, long required, long held) {
        Long prior = shortAt.putIfAbsent(key, held);
        if (prior != null && prior != held) inconsistent = true;
        return new Shortage<>(key, required);
    }

    // Price this row against all ready rows, including those allocated later. Blocked rows spend nothing.
    long missing(Shortage<K> gap) {
        long left = shortAt.get(gap.key) - used.getOrDefault(gap.key, 0L);
        // Conflicting snapshots invalidate the review. Never add two potentially unbounded requests.
        return gap.required - Math.max(0L, left);
    }

    boolean shared(Shortage<K> gap) {
        return used.containsKey(gap.key);
    }

    Shortage<K> include(Map<K, Long> cost, ToLongFunction<K> stock) {
        for (Map.Entry<K, Long> input : cost.entrySet()) {
            K key = input.getKey();
            long held = stock.applyAsLong(key);
            long prior = used.getOrDefault(key, 0L);
            if (held < prior || input.getValue() <= 0) throw new IllegalStateException("Invalid ME input balance");
            // Subtract first. The sum of two requests may exceed Long.MAX_VALUE.
            long left = held - prior;
            if (input.getValue() > left) return shortage(key, input.getValue(), held);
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
