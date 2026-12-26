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
        assertTrue(budget.shared(shortfall));
        assertEquals("steel", shortfall.key);
        assertEquals(8, budget.missing(shortfall));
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
        assertFalse(budget.shared(own));
        assertEquals(1, budget.missing(own));
    }

    @Test
    public void toppingUpAnIndependentSimulationInvalidatesTheReadySubset() {
        StockBudget<String> budget = new StockBudget<>();
        budget.shortage("steel", 49, 47);
        assertNull(budget.include(singletonMap("copper", 40L), key -> 40));
        assertTrue(budget.valid(key -> key.equals("steel") ? 47 : 40));
        assertFalse(budget.valid(key -> key.equals("steel") ? 48 : 40));
        assertFalse(budget.valid(key -> key.equals("steel") ? 47 : 39));
        budget.shortage("steel", 49, 48);
        assertFalse(budget.valid(key -> key.equals("steel") ? 48 : 40));
    }

    @Test
    public void zeroToOneAndSingleOrderDepletionRequireReview() {
        StockBudget<String> budget = new StockBudget<>();
        budget.shortage("steel", 1, 0);
        assertTrue(budget.valid(key -> 0));
        assertFalse(budget.valid(key -> 1));
        budget = new StockBudget<>();
        assertNull(budget.include(singletonMap("steel", 1L), key -> 1));
        assertFalse(budget.valid(key -> 0));
    }

    @Test
    public void simulatedGapIncludesReadyCostsInEitherOrder() {
        for (boolean rodsFirst : new boolean[] { true, false }) {
            StockBudget<String> budget = new StockBudget<>();
            if (rodsFirst) assertNull(budget.include(singletonMap("steel", 12L), key -> 47));
            StockBudget.Shortage<String> plates = budget.shortage("steel", 48, 47);
            if (!rodsFirst) assertNull(budget.include(singletonMap("steel", 12L), key -> 47));
            assertTrue(budget.shared(plates));
            assertEquals(13, budget.missing(plates));
            assertTrue(budget.valid(key -> 47));
            assertFalse(budget.valid(key -> 60));
        }
    }

    @Test
    public void laterReadyWorkUsesOnlyItsOwnStockAndCanIncreaseAnExistingGap() {
        StockBudget<String> budget = new StockBudget<>();
        assertNull(budget.include(singletonMap("steel", 12L), key -> 52));
        StockBudget.Shortage<String> plates = budget.include(singletonMap("steel", 48L), key -> 52);
        StockBudget.Shortage<String> copper = budget.shortage("copper", 41, 40);
        assertNull(budget.include(singletonMap("steel", 40L), key -> 52));
        assertEquals(48, budget.missing(plates));
        assertEquals(1, budget.missing(copper));
        assertFalse(budget.shared(copper));
    }

    @Test
    public void simulatedGapWithFullConsumptionNeverOverflows() {
        StockBudget<String> budget = new StockBudget<>();
        StockBudget.Shortage<String> gap = budget.shortage("steel", Long.MAX_VALUE, 1);
        assertNull(budget.include(singletonMap("steel", 1L), key -> 1));
        assertEquals(Long.MAX_VALUE, budget.missing(gap));
    }

    @Test
    public void combinedCostCannotWrapToFreeStock() {
        StockBudget<Integer> budget = new StockBudget<>();
        assertNull(budget.include(singletonMap(1, Long.MAX_VALUE - 1), key -> Long.MAX_VALUE));
        assertEquals(
            Long.MAX_VALUE - 1,
            budget.missing(budget.include(singletonMap(1, Long.MAX_VALUE), key -> Long.MAX_VALUE)));
        assertNull(budget.include(singletonMap(1, 1L), key -> Long.MAX_VALUE));
    }
}
