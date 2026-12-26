package com.gtie.forge;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.ToLongFunction;

/** One review in target order. Only whole, eligible rows count against the same stock. */
final class StockBudget<K> {

    private final Map<K, Long> used = new HashMap<>();
    private final Map<K, Long> shortAt = new HashMap<>();

    private final Map<K, Long> blocked = new LinkedHashMap<>();
    private final Map<K, Long> observed = new HashMap<>();
    private int excluded;
    private boolean incomplete;

    // Independent simulations can have different start times. Conflicting observations require a fresh review.
    private boolean inconsistent;

    // Partial evidence still helps individual rows but cannot establish a shopping list for all jobs.
    void incomplete() {
        incomplete = true;
    }

    // Inspect excluded jobs only after all ready rows have taken their share. Never reserve a partial row.
    Map<K, Long> shortages(Map<K, Long> cost, ToLongFunction<K> stock) {
        Map<K, Long> missing = new LinkedHashMap<>();
        for (Map.Entry<K, Long> input : cost.entrySet()) {
            K key = input.getKey();
            long held = stock.applyAsLong(key);
            if (held < 0 || input.getValue() <= 0) {
                incomplete = true;
                continue;
            }
            Long before = observed.putIfAbsent(key, held);
            if (before != null && before != held) inconsistent = true;
            blocked.merge(key, input.getValue(), StockPlan::add);
            long remaining = Math.max(0L, held - used.getOrDefault(key, 0L));
            if (input.getValue() <= remaining) continue;
            shortAt.put(key, held);
            missing.put(key, input.getValue() - remaining);
        }
        if (!missing.isEmpty()) excluded++;
        return missing;
    }

    // Combine full costs, including inputs that fit each job in isolation. Spend the remaining stock just once.
    Map<K, Long> refill() {
        if (excluded < 2 || incomplete || inconsistent) return Collections.emptyMap();
        Map<K, Long> refill = new LinkedHashMap<>();
        for (Map.Entry<K, Long> input : blocked.entrySet()) {
            K key = input.getKey();
            long required = StockPlan.add(input.getValue(), used.getOrDefault(key, 0L));
            if (required < 0) return Collections.emptyMap();
            long gap = required - observed.get(key);
            if (gap > 0) refill.put(key, gap);
        }
        if (refill.size() > StockInput.LIMIT) return Collections.emptyMap();
        shortAt.putAll(observed);
        return refill;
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
