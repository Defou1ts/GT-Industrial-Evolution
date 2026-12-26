package com.gtie.forge;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ToLongFunction;

/** One review in target order. Only whole, eligible rows count against the same stock. */
final class StockBudget<K> {

    private final Map<K, Long> used = new HashMap<>();
    private final Map<K, Long> shortAt = new HashMap<>();

    // Independent simulations can have different start times. Conflicting observations require a fresh review.
    private boolean inconsistent;

    // Inspect excluded jobs only after all ready rows have taken their share. Never reserve a partial row.
    Map<K, Long> shortages(Map<K, Long> cost, ToLongFunction<K> stock) {
        Map<K, Long> missing = new LinkedHashMap<>();
        for (Map.Entry<K, Long> input : cost.entrySet()) {
            K key = input.getKey();
            long held = stock.applyAsLong(key);
            if (held < 0) continue; // No reliable starting quantity for this item.
            long remaining = Math.max(0L, held - used.getOrDefault(key, 0L));
            if (input.getValue() <= remaining) continue;
            Long prior = shortAt.putIfAbsent(key, held);
            if (prior != null && prior != held) inconsistent = true;
            missing.put(key, input.getValue() - remaining);
        }
        return missing;
    }

    boolean shared(K key) {
        return used.containsKey(key);
    }

    boolean include(Map<K, Long> cost, ToLongFunction<K> stock) {
        for (Map.Entry<K, Long> input : cost.entrySet()) {
            K key = input.getKey();
            long held = stock.applyAsLong(key);
            long prior = used.getOrDefault(key, 0L);
            if (held < prior || input.getValue() <= 0) throw new IllegalStateException("Invalid ME input balance");
            // Subtract first. The sum of two requests may exceed Long.MAX_VALUE.
            long left = held - prior;
            if (input.getValue() > left) return false;
        }
        cost.forEach((key, units) -> used.merge(key, units, Long::sum));
        return true;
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
