package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import gregtech.api.enums.MetaTileEntityIDs;

public final class LineBalanceTest {

    @Test
    public void controllerChargeAndMissedPaymentsStaySeparateFromRecipeTicks() {
        LineBalance line = new LineBalance();
        for (int i = 0; i < 20; i++) {
            LineBalance.Tick tick = new LineBalance.Tick();
            assertTrue(tick.buffer(130));
            assertTrue(tick.load(126, 30, 96));
            assertTrue(tick.controller(0, i < 12 ? -16 : 0, i < 12 ? 16 : 0));
            assertTrue(tick.controller(0, i < 15 ? -16 : 0, i < 15 ? 16 : 0));
            assertTrue(line.accept(tick, 2, 4));
        }
        assertEquals(2, line.controllers);
        assertEquals(8, line.shortTicks);
        assertEquals(432, line.controllerEU);
        assertEquals(1920, line.consumption);
        assertEquals(2432, line.deficit());
        assertEquals(line.deficit(), line.battery + line.reserve);
    }

    @Test
    public void controllerNeedsAnExactDebitAndUnchangedCoverage() {
        LineBalance line = new LineBalance();
        LineBalance.Tick tick = new LineBalance.Tick();
        assertFalse(tick.controller(0, 1, -1));
        assertFalse(tick.controller(126, 111, 15));
        assertFalse(tick.controller(126, 126, 16));
        assertFalse(tick.controller(252, 236, 16));
        assertTrue(tick.buffer(130));
        assertTrue(tick.controller(126, 110, 16));
        assertTrue(line.accept(tick, 2, 4));
        assertFalse(line.accept(new LineBalance.Tick(), 2, 4));
        assertEquals(16, line.controllerEU);
        assertEquals(0, line.shortTicks);
        assertEquals(-110, line.reserve);
        assertEquals(20, line.deficit());
    }

    @Test
    public void chemicalBathAtMVAccountsForPaidTicksAndChargingSeparately() {
        assertTrue(MvLineMeter.supportedLoad(MetaTileEntityIDs.CHEMICAL_BATH_MV.ID));
        assertFalse(MvLineMeter.supportedLoad(MetaTileEntityIDs.CHEMICAL_BATH_LV.ID));
        assertFalse(MvLineMeter.supportedLoad(MetaTileEntityIDs.CHEMICAL_BATH_HV.ID));
        LineBalance line = new LineBalance();
        for (int i = 0; i < 20; i++) {
            LineBalance.Tick tick = new LineBalance.Tick();
            assertTrue(tick.buffer(130));
            assertTrue(tick.load(126, 6, 120));
            assertTrue(line.accept(tick, 2, 4));
        }
        assertTrue(line.complete());
        assertEquals(2400, line.consumption);
        assertEquals(-120, line.reserve);
        assertEquals(80, line.loss);
        assertEquals(2480, line.deficit());
    }

    @Test
    public void twoLoadsAndTwoSourcesOverOneWindow() {
        LineBalance line = new LineBalance();
        LineBalance.Tick tick = new LineBalance.Tick();
        assertTrue(tick.generator(130, -10));
        assertTrue(tick.buffer(130));
        assertTrue(tick.load(126, 30, 96));
        assertTrue(tick.load(126, 6, 120));
        for (int i = 0; i < 20; i++) {
            assertFalse(line.complete());
            assertTrue(line.accept(tick, 2, 2));
        }
        assertTrue(line.complete());
        assertFalse(line.accept(tick, 2, 2));
        assertEquals(2400, line.generation);
        assertEquals(4320, line.consumption);
        assertEquals(2600, line.battery);
        assertEquals(-520, line.reserve);
        assertEquals(160, line.loss);
        assertEquals(2080, line.deficit());
        assertEquals(line.consumption + line.loss, line.generation + line.battery + line.reserve);
    }

    @Test
    public void idleChargingIsNotRecipeUseAndAnUnexplainedFlowIsUnknown() {
        LineBalance line = new LineBalance();
        LineBalance.Tick tick = new LineBalance.Tick();
        assertFalse(tick.generator(128, 0));
        assertFalse(tick.generator(130, -131));
        assertFalse(tick.buffer(-130));
        assertTrue(tick.generator(130, 70));
        assertFalse(line.accept(tick, 2, 1));
        assertFalse(tick.load(126, 0, 0));
        assertTrue(tick.load(126, 126, 0));
        assertFalse(line.accept(tick, 1, 1));
        assertFalse(line.accept(tick, 2, 0));
        assertTrue(line.accept(tick, 2, 1));
        assertEquals(0, line.consumption);
        assertEquals(0, line.deficit());
        assertEquals(-196, line.reserve);
        assertEquals(200, line.generation);
    }

    @Test
    public void twoSegmentsRequireBothLossesAndRespectTheWeakerCable() {
        LineBalance line = new LineBalance();
        LineBalance.Tick tick = new LineBalance.Tick();
        assertTrue(tick.generator(130, 0));
        assertTrue(tick.buffer(130));
        assertTrue(tick.load(123, 27, 96));
        assertTrue(tick.load(123, 91, 32));
        assertFalse(line.accept(tick, 2, 1, 3, 4));
        assertFalse(line.accept(tick, 2, 4, 3, 1));
        assertFalse(line.accept(tick, 2, 4, 2, 4));
        assertFalse(line.accept(tick, 2, 4, -1, 4));
        assertFalse(line.accept(tick, 2, 4, 126, 4));
        assertTrue(line.accept(tick, 2, 4, 3, 2));
        assertEquals(4, line.supplyCableLoss);
        assertEquals(6, line.loadCableLoss);
        assertEquals(14, line.loss);
        assertEquals(12, line.deficit());
        assertEquals(line.consumption + line.loss, line.generation + line.battery + line.reserve);
    }

    @Test
    public void onlyCrossingPacketsUseTheFarCableAndItsAmpLimit() {
        LineBalance line = new LineBalance();
        LineBalance.Tick tick = new LineBalance.Tick();
        assertTrue(tick.buffer(390));
        assertTrue(tick.controller(126, 110, 16));
        assertTrue(tick.load(126, 30, 96));
        tick.endSupplySegment();
        assertTrue(tick.load(123, 3, 120));
        assertFalse(line.accept(tick, 2, 2, 3, 1));
        assertFalse(line.accept(tick, 2, 3, 2, 1));
        assertTrue(line.accept(tick, 2, 3, 3, 1));
        assertEquals(252, line.nearInput);
        assertEquals(123, line.farInput);
        assertEquals(6, line.supplyCableLoss);
        assertEquals(3, line.loadCableLoss);
        assertEquals(15, line.loss);
        assertEquals(247, line.deficit());
        assertEquals(line.deficit(), line.battery + line.reserve);
    }

    @Test
    public void matchingTotalsCannotHideTheWrongDistributionAcrossCables() {
        LineBalance line = new LineBalance();
        LineBalance.Tick tick = new LineBalance.Tick();
        assertTrue(tick.buffer(260));
        assertTrue(tick.load(125, 125, 0));
        tick.endSupplySegment();
        assertTrue(tick.load(125, 125, 0));
        assertFalse(line.accept(tick, 2, 2, 2, 1));
        assertEquals(0, line.nearInput);
        assertEquals(0, line.farInput);
    }

    @Test
    public void bothSidesOfHostTickAcrossRingWrap() {
        GtEnergyCounter counter = new GtEnergyCounter();
        long[] in = { 999, 0, 0, 0, 126 }, out = { 111, 0, 0, 0, 130 };
        assertTrue(counter.advance(90, 4, in, out));
        in[4] += 126;
        in[0] = 252;
        out[0] = 0;
        assertTrue(counter.advance(91, 0, in, out));
        assertEquals(378, counter.input);
        assertEquals(0, counter.output);
        out[0] = 130;
        out[1] = 130;
        assertTrue(counter.advance(92, 1, in, out));
        assertEquals(0, counter.input);
        assertEquals(260, counter.output);
        assertFalse(counter.advance(94, 2, in, out));
        assertFalse(counter.advance(93, 3, in, out));
        assertFalse(counter.advance(93, 2, in, new long[4]));
        out[1] = 0;
        assertFalse(counter.advance(93, 2, in, out));
    }
}
