package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import io.netty.buffer.Unpooled;

public final class LanePlanTest {

    @Test
    public void fixtureB() {
        LanePlan base = LanePlan.size(1, 12, 32, 1000, 100, 2, 0);
        assertEquals("100", base.rate(1));
        assertEquals("800", base.rate(base.productive));
        assertEquals(200, base.gap);
        assertEquals(10, base.lanes);
        assertEquals(3, base.sections);
        LanePlan shared = LanePlan.size(1, 12, 32, 1000, 90, 3, 1);
        assertEquals(12, shared.lanes);
        assertEquals(11, shared.productive);
        assertEquals(352, shared.peak);
        assertEquals(4, shared.sections);
        assertEquals("990", shared.rate(shared.productive));
        assertEquals(10, shared.gap);
        assertEquals(0, LanePlan.size(1, 12, 32, 1000, 90, 4, 1).gap);
        assertEquals(0, LanePlan.size(1, 12, 32, 1000, 90, 3, 0).gap);
    }

    @Test
    public void physicalBaysAndExactFractions() {
        LanePlan plan = LanePlan.size(4, 112, 128, 120, 80, 2, 3);
        assertEquals("~34.29", plan.rate(1));
        assertEquals(4, plan.lanes);
        assertEquals(2, plan.sections);
        assertEquals(0, plan.gap);
        assertEquals(
            "37.5",
            LanePlan.size(1, 32, 8, 100, 100, 1, 0)
                .rate(1));
        assertEquals(1, LanePlan.size(1, 32, 8, 38, 100, 1, 3).gap);
        assertEquals(0, LanePlan.size(1, 32, 8, 75, 100, 1, 2).gap);
        assertEquals(100, LanePlan.size(1, 32, 8, 100, 100, 1, 4).gap);
        assertEquals(65536, LanePlan.size(64, 1, 512, 99999, 100, 32, 0).peak);
        assertEquals(
            (99999L * 100 * Integer.MAX_VALUE + 1199) / 1200,
            LanePlan.size(1, Integer.MAX_VALUE, 1, 99999, 1, 32, 0).lanes);
    }

    @Test
    public void noExternalSupplyOrPickup() {
        MachineRunway left = MachineRunway.bound(28, 8, 96, 8192, 1024, 11, 64, 1);
        assertEquals(43, left.time);
        assertEquals(3, left.energy);
        assertEquals(12, left.feed);
        assertEquals(3, left.units());
        assertEquals(
            0,
            MachineRunway.bound(28, 8, 96, 1919, 1024, 11, 64, 1)
                .units());
        assertEquals(
            1,
            MachineRunway.bound(28, 8, 96, 1920, 1024, 11, 64, 1)
                .units());
        // Stored EU can pay the next operation but still miss the GT start gate.
        assertEquals(
            4,
            MachineRunway.bound(10, 0, 32, 1343, 1024, 9, 64, 4)
                .units());
        assertEquals(
            8,
            MachineRunway.bound(10, 0, 32, 1344, 1024, 9, 64, 4)
                .units());
        assertEquals(
            4,
            MachineRunway.bound(10, 0, 32, 8192, 1024, 9, 7, 4)
                .units());
        assertEquals(
            0,
            MachineRunway.bound(10, 0, 32, 8192, 1024, 9, 3, 4)
                .units());
        assertEquals(
            8,
            MachineRunway.bound(10, 0, 32, 8192, 1024, 1, 64, 4)
                .units());
        assertEquals(
            0,
            MachineRunway.bound(1201, 0, 1, 8192, 1024, 2, 64, 4)
                .units());
        assertEquals(
            4,
            MachineRunway.bound(1201, 1, 1, 8192, 1024, 2, 64, 4)
                .units());
        assertNull(MachineRunway.bound(28, -100, 96, 8192, 1024, 11, 64, 1));
        assertNull(MachineRunway.bound(28, 28, 96, 8192, 1024, 11, 64, 1));
    }

    @Test
    public void checkEveryEventAgainstTickByTickProduction() {
        java.util.Random random = new java.util.Random(22);
        for (int i = 0; i < 1200; i++) {
            int ticks = 1 + random.nextInt(1500), progress = random.nextInt(ticks);
            int eut = 1 + random.nextInt(128), stored = random.nextInt(8193);
            int start = 1 + random.nextInt(1024), batches = 1 + random.nextInt(64);
            int room = random.nextInt(65), n = 1 + random.nextInt(4);
            MachineRunway sample = MachineRunway.bound(ticks, progress, eut, stored, start, batches, room, n);
            CycleTrace trace = new CycleTrace(sample, null);
            assertTrue(trace.last() <= 66);
            int made = 0, paid = 0, time = 0;
            for (int k = 0; k <= trace.last(); k++) {
                CycleTrace.Frame frame = trace.at(k);
                assertTrue(k == 0 ? frame.tick == 0 : frame.tick > time);
                while (time < frame.tick) {
                    time++;
                    if (room < n || batches < 0 || stored < eut || progress == 0 && made > 0 && stored < start)
                        continue;
                    paid += eut;
                    stored -= eut;
                    if (++progress == ticks) {
                        made += n;
                        room -= n;
                        progress = 0;
                        batches--;
                    }
                }
                assertEquals(made, frame.total());
                assertEquals(paid, frame.a.paid);
                assertEquals(progress, frame.a.progress);
            }
            assertEquals(1200, time);
            assertEquals(sample.units(), made);
        }
    }

    @Test
    public void replayIndependentMachinesAndDebitOnlyFutureTicks() {
        MachineRunway a = MachineRunway.bound(28, 8, 96, 8192, 1024, 11, 64, 1);
        MachineRunway b = MachineRunway.bound(28, 0, 96, 8192, 1024, 2, 64, 1);
        CycleTrace trace = new CycleTrace(a, b);
        assertEquals(20, trace.at(1).tick);
        assertEquals(
            1,
            trace.at(1)
                .total());
        assertEquals(1920, trace.at(1).a.paid);
        assertEquals(20, trace.at(1).b.progress);
        CycleTrace.Frame end = trace.at(trace.last());
        assertEquals(6, end.total());
        assertEquals(CycleTrace.State.CHARGE, end.a.state);
        assertEquals(CycleTrace.State.FEED, end.b.state);
        assertEquals(7296, end.a.paid);
        assertEquals(8064, end.b.paid);
        assertEquals(
            0,
            trace.at(0)
                .total());
        assertEquals(8, trace.at(0).a.progress);
        CycleTrace replay = new CycleTrace(a, b);
        for (int i = trace.last(); i >= 0; i--) {
            assertEquals(trace.at(i).tick, replay.at(i).tick);
            assertEquals(
                trace.at(i)
                    .total(),
                replay.at(i)
                    .total());
            assertEquals(trace.at(i).b.paid, replay.at(i).b.paid);
        }
        assertEquals(8192, a.stored);
        assertEquals(8, a.progress);
    }

    @Test
    public void stopWithoutPhantomOutputOrOverflow() {
        MachineRunway a = MachineRunway.bound(28, 10, 96, 191, 1024, 1, 64, 4);
        MachineRunway b = MachineRunway.bound(28, 10, 96, 8192, 1024, 1, 3, 4);
        CycleTrace.Frame stop = new CycleTrace(a, b).at(1);
        assertEquals(1, stop.tick);
        assertEquals(0, stop.total());
        assertEquals(96, stop.a.paid);
        assertEquals(0, stop.b.paid);
        assertEquals(CycleTrace.State.POWER, stop.a.state);
        assertEquals(CycleTrace.State.SPACE, stop.b.state);
        MachineRunway longCycle = MachineRunway.bound(Integer.MAX_VALUE, Integer.MAX_VALUE - 1, 1, 32768, 1, 64, 64, 1);
        CycleTrace.Frame last = new CycleTrace(longCycle, null).at(2);
        assertEquals(1200, last.tick);
        assertEquals(1, last.total());
        assertEquals(1200, last.a.paid);
    }

    @Test
    public void boundedSnapshotWireFormat() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            MachineRunway.bound(28, 8, 96, 32768, 4096, 64, 64, 4)
                .write(buf);
            assertEquals(12, buf.readableBytes());
            MachineRunway copy = MachineRunway.read(buf, 28, 96, 4);
            assertEquals(32768, copy.stored);
            assertEquals(260, copy.feed);
            for (int i = 0; i < MachineRunway.BYTES; i++) {
                buf.setIndex(0, i);
                assertNull(MachineRunway.read(buf, 28, 96, 4));
            }
            for (int i = 0; i < MachineRunway.BYTES; i++) {
                buf.setIndex(0, MachineRunway.BYTES);
                int old = buf.getUnsignedByte(i);
                buf.setByte(i, 255);
                assertNull(MachineRunway.read(buf, 28, 96, 4));
                buf.setByte(i, old);
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void pairRequestHasExactlyTwoPositions() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeInt(42)
                .writeByte(1)
                .writeByte(3)
                .writeByte(2);
            assertNull(CapacitySync.decode(3, buf));
            assertEquals(4, CapacitySync.decode(1, buf).length);
            buf.readerIndex(0);
            buf.writeByte(6)
                .writeByte(7)
                .writeByte(255);
            assertNull(CapacitySync.decode(1, buf));
            assertNull(CapacitySync.decode(4, buf));
            int[] pair = CapacitySync.decode(3, buf);
            assertEquals(7, pair.length);
            assertEquals(42, pair[0]);
            assertEquals(255, pair[6]);
            buf.readerIndex(0);
            buf.writeByte(0);
            assertNull(CapacitySync.decode(3, buf));
        } finally {
            buf.release();
        }
    }

    @Test
    public void independentBottlenecks() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            MachineRunway.bound(28, 8, 96, 8192, 1024, 11, 64, 1)
                .write(buf);
            MachineRunway.bound(28, 8, 96, 8192, 1024, 11, 1, 1)
                .write(buf);
            MachineRunway a = MachineRunway.read(buf, 28, 96, 1), b = MachineRunway.read(buf, 28, 96, 1);
            assertEquals(3, a.units());
            assertEquals(1, b.units());
            assertEquals(4, a.units() + b.units());
            assertNull(MachineRunway.read(buf, 28, 96, 1));
            buf.readerIndex(0);
            assertNull(MachineRunway.read(buf, 28, 96, 4));
        } finally {
            buf.release();
        }
    }

    @Test
    public void proposedStructureGates() {
        assertEquals("HV", LanePlan.tier(4));
        assertEquals("EV", LanePlan.tier(5));
        assertEquals("IV", LanePlan.tier(9));
        assertEquals("LuV", LanePlan.tier(13));
        assertEquals("ZPM", LanePlan.tier(17));
        assertNull(LanePlan.tier(33));
    }

    @Test
    public void rejectInvalidScenario() {
        assertFalse(LanePlan.valid(0, 100, 2, 0));
        assertFalse(LanePlan.valid(100000, 100, 2, 0));
        assertFalse(LanePlan.valid(1, 0, 1, 0));
        assertFalse(LanePlan.valid(1, 101, 1, 0));
        assertFalse(LanePlan.valid(1, 90, 33, 0));
        assertFalse(LanePlan.valid(1, 90, 0, 0));
        assertFalse(LanePlan.valid(1, 90, 3, 13));
        assertFalse(LanePlan.valid(1, 90, 3, -1));
        assertNull(LanePlan.size(0, 12, 32, 1000, 90, 3, 1));
        assertNull(LanePlan.size(1, 0, 32, 1000, 90, 3, 1));
        assertNull(LanePlan.size(1, 12, 513, 1000, 90, 3, 1));
    }

    @Test
    public void invalidProfileNeverBecomesZero() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            assertNull(ProcessProfile.read(buf));
            buf.writeByte(0);
            assertNull(ProcessProfile.read(buf));
            buf.writeByte(255);
            assertNull(ProcessProfile.read(buf));
            buf.writeByte(0)
                .writeZero(40);
            assertNull(ProcessProfile.read(buf));
            buf.clear();
            buf.writeByte(1);
            assertEquals(ProcessProfile.Status.RESCAN, ProcessProfile.read(buf).status);
            buf.writeByte(1)
                .writeByte(0);
            assertNull(ProcessProfile.read(buf));
        } finally {
            buf.release();
        }
    }
}
