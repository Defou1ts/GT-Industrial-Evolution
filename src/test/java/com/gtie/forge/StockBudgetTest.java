package com.gtie.forge;

import static java.util.Collections.singletonMap;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.Test;

public class StockBudgetTest {

    @Test
    public void failedRowTakesNothingAndSharedShortageUsesRemainingStock() {
        StockBudget<String> budget = new StockBudget<>();
        assertNull(budget.include(singletonMap("steel", 48L), key -> 52));
        Map<String, Long> both = new LinkedHashMap<>();
        both.put("copper", 40L);
        both.put("steel", 12L);
        StockBudget.Shortage<String> shortfall = budget.include(both, key -> 52);
        assertTrue(shortfall.shared);
        assertEquals("steel", shortfall.key);
        assertEquals(8, shortfall.missing);
        assertNull(budget.include(singletonMap("copper", 52L), key -> 52));
        assertTrue(budget.valid(key -> 52));
        assertFalse(budget.valid(key -> key.equals("steel") ? 60 : 52));
        assertFalse(budget.valid(key -> key.equals("copper") ? 51 : 52));
    }

    @Test
    public void exactFitAndSurplusRemainValidUntilSomethingIsShort() {
        StockBudget<String> budget = new StockBudget<>();
        assertNull(budget.include(singletonMap("steel", 48L), key -> 60));
        assertNull(budget.include(singletonMap("steel", 12L), key -> 60));
        assertTrue(budget.valid(key -> 61));
        assertFalse(budget.valid(key -> 59));
        StockBudget.Shortage<String> own = budget.include(singletonMap("iron", 1L), key -> 0);
        assertFalse(own.shared);
        assertEquals(1, own.missing);
    }

    @Test
    public void toppingUpAnIndependentSimulationInvalidatesTheReadySubset() {
        StockBudget<String> budget = new StockBudget<>();
        budget.watchShortage("steel", 47);
        assertNull(budget.include(singletonMap("copper", 40L), key -> 40));
        assertTrue(budget.valid(key -> key.equals("steel") ? 47 : 40));
        assertFalse(budget.valid(key -> key.equals("steel") ? 48 : 40));
        assertFalse(budget.valid(key -> key.equals("steel") ? 47 : 39));
        budget.watchShortage("steel", 48);
        assertFalse(budget.valid(key -> key.equals("steel") ? 48 : 40));
    }

    @Test
    public void zeroToOneAndSingleOrderDepletionRequireReview() {
        StockBudget<String> budget = new StockBudget<>();
        budget.watchShortage("steel", 0);
        assertTrue(budget.valid(key -> 0));
        assertFalse(budget.valid(key -> 1));
        budget = new StockBudget<>();
        assertNull(budget.include(singletonMap("steel", 1L), key -> 1));
        assertFalse(budget.valid(key -> 0));
    }

    @Test
    public void combinedCostCannotWrapToFreeStock() {
        StockBudget<Integer> budget = new StockBudget<>();
        assertNull(budget.include(singletonMap(1, Long.MAX_VALUE - 1), key -> Long.MAX_VALUE));
        assertEquals(
            Long.MAX_VALUE - 1,
            budget.include(singletonMap(1, Long.MAX_VALUE), key -> Long.MAX_VALUE).missing);
        assertNull(budget.include(singletonMap(1, 1L), key -> Long.MAX_VALUE));
    }
}
