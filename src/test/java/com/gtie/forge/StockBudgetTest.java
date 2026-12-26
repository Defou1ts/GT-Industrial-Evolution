package com.gtie.forge;

import static java.util.Collections.singletonMap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

public class StockBudgetTest {

    @Test
    public void failedRowTakesNothingAndSharedShortageUsesRemainingStock() {
        StockBudget<String> budget = new StockBudget<>();
        assertTrue(budget.include(singletonMap("steel", 48L), key -> 52));
        Map<String, Long> both = new LinkedHashMap<>();
        both.put("copper", 40L);
        both.put("steel", 12L);
        assertFalse(budget.include(both, key -> 52));
        assertEquals(singletonMap("steel", 8L), budget.shortages(both, key -> 52));
        assertTrue(budget.shared("steel"));
        assertTrue(budget.include(singletonMap("copper", 52L), key -> 52));
        assertTrue(budget.valid(key -> 52));
        assertFalse(budget.valid(key -> key.equals("steel") ? 60 : 52));
        assertFalse(budget.valid(key -> key.equals("copper") ? 51 : 52));
    }

    @Test
    public void exactFitAndSurplusRemainValidUntilSomethingIsShort() {
        StockBudget<String> budget = new StockBudget<>();
        assertTrue(budget.include(singletonMap("steel", 48L), key -> 60));
        assertTrue(budget.include(singletonMap("steel", 12L), key -> 60));
        assertTrue(budget.valid(key -> 61));
        assertFalse(budget.valid(key -> 59));
        assertFalse(budget.include(singletonMap("iron", 1L), key -> 0));
        assertFalse(budget.shared("iron"));
        assertEquals(singletonMap("iron", 1L), budget.shortages(singletonMap("iron", 1L), key -> 0));
    }

    @Test
    public void toppingUpAnIndependentSimulationInvalidatesTheReadySubset() {
        StockBudget<String> budget = new StockBudget<>();
        budget.shortages(singletonMap("steel", 49L), key -> 47);
        assertTrue(budget.include(singletonMap("copper", 40L), key -> 40));
        assertTrue(budget.valid(key -> key.equals("steel") ? 47 : 40));
        assertFalse(budget.valid(key -> key.equals("steel") ? 48 : 40));
        assertFalse(budget.valid(key -> key.equals("steel") ? 47 : 39));
        budget.shortages(singletonMap("steel", 49L), key -> 48);
        assertFalse(budget.valid(key -> key.equals("steel") ? 48 : 40));
    }

    @Test
    public void zeroToOneAndSingleOrderDepletionRequireReview() {
        StockBudget<String> budget = new StockBudget<>();
        budget.shortages(singletonMap("steel", 1L), key -> 0);
        assertTrue(budget.valid(key -> 0));
        assertFalse(budget.valid(key -> 1));
        budget = new StockBudget<>();
        assertTrue(budget.include(singletonMap("steel", 1L), key -> 1));
        assertFalse(budget.valid(key -> 0));
    }

    @Test
    public void simulatedGapIncludesReadyCostsWithoutClaimingSurplus() {
        StockBudget<String> budget = new StockBudget<>();
        assertTrue(budget.include(singletonMap("steel", 12L), key -> 47));
        assertEquals(singletonMap("steel", 13L), budget.shortages(singletonMap("steel", 48L), key -> 47));
        assertTrue(budget.shared("steel"));
        assertTrue(budget.valid(key -> 47));
        assertFalse(budget.valid(key -> 60));
        assertTrue(
            budget.shortages(singletonMap("steel", 48L), key -> 61)
                .isEmpty());
    }

    @Test
    public void laterReadyWorkCanAddAnotherShortageWithoutSpendingTheBlockedRow() {
        StockBudget<String> budget = new StockBudget<>();
        assertTrue(budget.include(singletonMap("steel", 12L), key -> 52));
        Map<String, Long> cost = new LinkedHashMap<>();
        cost.put("steel", 48L);
        cost.put("copper", 40L);
        assertFalse(budget.include(cost, key -> 52));
        assertTrue(budget.include(singletonMap("steel", 40L), key -> 52));
        assertTrue(budget.include(singletonMap("copper", 13L), key -> 52));
        Map<String, Long> gaps = budget.shortages(cost, key -> 52);
        assertEquals(2, gaps.size());
        assertEquals(Long.valueOf(48), gaps.get("steel"));
        assertEquals(Long.valueOf(1), gaps.get("copper"));
        assertTrue(budget.valid(key -> 52));
        assertFalse(budget.valid(key -> key.equals("copper") ? 53 : 52));
    }

    @Test
    public void independentGapsWatchBothAmountsAndIgnoreAnUnknownQuantity() {
        StockBudget<String> budget = new StockBudget<>();
        Map<String, Long> cost = new LinkedHashMap<>();
        cost.put("iron", 3L);
        cost.put("copper", 5L);
        cost.put("unknown", 7L);
        Map<String, Long> gaps = budget.shortages(cost, key -> key.equals("unknown") ? -1 : 2);
        assertEquals(2, gaps.size());
        assertEquals(Long.valueOf(1), gaps.get("iron"));
        assertEquals(Long.valueOf(3), gaps.get("copper"));
        assertFalse(budget.shared("iron"));
        assertTrue(budget.valid(key -> 2));
        for (String changed : gaps.keySet()) assertFalse(budget.valid(key -> changed.equals(key) ? 3 : 2));
    }

    @Test
    public void simulatedGapWithFullConsumptionNeverOverflows() {
        StockBudget<String> budget = new StockBudget<>();
        assertTrue(budget.include(singletonMap("steel", 1L), key -> 1));
        Map<String, Long> cost = singletonMap("steel", Long.MAX_VALUE);
        assertEquals(cost, budget.shortages(cost, key -> 1));
    }

    @Test
    public void twoSimulationsCountTheSameStockOnlyOnceInEitherOrder() {
        for (long first : new long[] { 32, 576 }) {
            StockBudget<String> budget = new StockBudget<>();
            assertEquals(singletonMap("slice", first - 20), budget.shortages(singletonMap("slice", first), key -> 20));
            assertTrue(
                budget.refill()
                    .isEmpty());
            long second = 608 - first;
            assertEquals(
                singletonMap("slice", second - 20),
                budget.shortages(singletonMap("slice", second), key -> 20));
            assertEquals(singletonMap("slice", 588L), budget.refill());
            assertTrue(budget.valid(key -> 20));
            assertFalse(budget.valid(key -> 608));
        }
    }

    @Test
    public void refillIncludesIngredientsThatFitEitherRowButNotBothAfterReadyWork() {
        StockBudget<String> budget = new StockBudget<>();
        assertTrue(budget.include(singletonMap("steel", 4L), key -> 10));
        for (String metal : new String[] { "tin", "zinc" }) {
            Map<String, Long> cost = new LinkedHashMap<>();
            cost.put("steel", 5L);
            cost.put(metal, 3L);
            assertEquals(singletonMap(metal, 2L), budget.shortages(cost, key -> key.equals("steel") ? 10 : 1));
        }
        Map<String, Long> refill = budget.refill();
        assertEquals(3, refill.size());
        assertEquals(Long.valueOf(4), refill.get("steel"));
        assertEquals(Long.valueOf(2), refill.get("tin"));
        assertEquals(Long.valueOf(2), refill.get("zinc"));
        assertTrue(budget.valid(key -> key.equals("steel") ? 10 : 1));
        assertFalse(budget.valid(key -> key.equals("steel") ? 11 : 1));
    }

    @Test
    public void partialConflictingOrUnrepresentableCostsNeverGiveAnAllJobsQuote() {
        StockBudget<String> budget = new StockBudget<>();
        budget.shortages(singletonMap("a", 3L), key -> 1);
        budget.shortages(singletonMap("b", 3L), key -> 1);
        budget.incomplete();
        assertTrue(
            budget.refill()
                .isEmpty());
        budget = new StockBudget<>();
        budget.shortages(singletonMap("a", 3L), key -> 1);
        budget.shortages(singletonMap("a", 3L), key -> 2);
        assertTrue(
            budget.refill()
                .isEmpty());
        assertFalse(budget.valid(key -> 2));
        budget = new StockBudget<>();
        budget.shortages(singletonMap("a", Long.MAX_VALUE), key -> 0);
        budget.shortages(singletonMap("a", 1L), key -> 0);
        assertTrue(
            budget.refill()
                .isEmpty());
        budget = new StockBudget<>();
        Map<String, Long> many = new LinkedHashMap<>();
        for (int i = 0; i < 64; i++) many.put("input" + i, 5L);
        budget.shortages(many, key -> 3);
        budget.shortages(singletonMap("extra", 1L), key -> 0);
        assertTrue(
            budget.refill()
                .isEmpty());
    }

    @Test
    public void combinedCostCannotWrapToFreeStock() {
        StockBudget<Integer> budget = new StockBudget<>();
        assertTrue(budget.include(singletonMap(1, Long.MAX_VALUE - 1), key -> Long.MAX_VALUE));
        assertFalse(budget.include(singletonMap(1, Long.MAX_VALUE), key -> Long.MAX_VALUE));
        assertEquals(
            singletonMap(1, Long.MAX_VALUE - 1),
            budget.shortages(singletonMap(1, Long.MAX_VALUE), key -> Long.MAX_VALUE));
        assertTrue(budget.include(singletonMap(1, 1L), key -> Long.MAX_VALUE));
    }
}
