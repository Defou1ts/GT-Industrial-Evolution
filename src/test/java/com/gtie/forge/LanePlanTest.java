package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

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
            MachineRunway a = MachineRunway.read(buf, 1), b = MachineRunway.read(buf, 1);
            assertEquals(3, a.units());
            assertEquals(1, b.units());
            assertEquals(4, a.units() + b.units());
            assertNull(MachineRunway.read(buf, 1));
            buf.readerIndex(0);
            assertNull(MachineRunway.read(buf, 4));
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
