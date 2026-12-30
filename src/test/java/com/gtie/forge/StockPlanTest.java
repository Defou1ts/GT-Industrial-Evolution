package com.gtie.forge;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class StockPlanTest {

    @Test
    public void alternativesNeedAProvenPhysicalOutput() {
        StockPlan plan = new StockPlan(3, 1, StockPlan.VARIABLE);
        assertEquals(5, plan.request(9));
        assertEquals(-1, plan.rounded(9));
        assertEquals(0, plan.request(4));
        assertEquals(6, StockPlan.production(0, 2, 3));
        assertEquals(8, StockPlan.production(4, 4, 1));
        assertEquals(999999, StockPlan.production(1, 2, 499999));
        assertEquals(-1, StockPlan.production(2, 2, 499999));
        assertEquals(-1, StockPlan.production(0, Long.MAX_VALUE, 2));
        assertEquals(-1, StockPlan.production(0, 2, Long.MAX_VALUE));
        assertEquals(-1, StockPlan.production(-1, 2, 1));
        assertEquals(-1, StockPlan.production(1, 0, 1));
        assertEquals(-1, StockPlan.production(1, 2, -1));
    }

    @Test
    public void netDemandSurvivesPartialDelivery() {
        for (int delivered = 0; delivered <= 16; delivered++) {
            StockPlan plan = new StockPlan(80 + delivered, 16 - delivered, 6);
            assertEquals(32, plan.shortage(128));
            assertEquals(36, plan.rounded(128));
        }
        assertEquals(0, new StockPlan(80, 48, 6).rounded(128));
        assertEquals(0, new StockPlan(80, 52, 6).shortage(128));
        assertEquals(40, new StockPlan(24, 0, 8).rounded(64));
        assertEquals(4, new StockPlan(12, 0, 0).shortage(16));
    }

    @Test
    public void neverConvertAmbiguityOrOverflowToSupply() {
        assertEquals(-1, new StockPlan(-1, 16, 4).shortage(128));
        assertEquals(-1, new StockPlan(80, -1, 4).rounded(128));
        assertEquals(-1, new StockPlan(12, 0, 0).rounded(16));
        assertEquals(-1, StockPlan.add(Long.MAX_VALUE, 1));
        assertEquals(-1, StockPlan.add(-1, 16));
        assertEquals(-1, StockPlan.add(4, -1));
        assertEquals(0, new StockPlan(Long.MAX_VALUE, Long.MAX_VALUE, 1).shortage(16));
        assertEquals(Long.MAX_VALUE, new StockPlan(1, 0, Long.MAX_VALUE).rounded(999999));
    }
}
