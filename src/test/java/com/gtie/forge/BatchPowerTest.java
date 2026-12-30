package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.FabricationPlan.Lane;

import io.netty.buffer.Unpooled;

public final class BatchPowerTest {

    private static Lane load(int rate, int ticks, int count) {
        return new Lane(1, null, null, rate, ticks, null, null, count);
    }

    @Test
    public void lastStartAndLastDebitBothMatter() {
        BatchPower.Charge charge = BatchPower.Charge.of(8895, 32768, 4096);
        Lane four = load(64, 25, 4);
        assertEquals(8896, charge.required(four));
        assertEquals(1, charge.gap(four));
        assertEquals(
            0,
            BatchPower.Charge.of(8896, 32768, 4096)
                .gap(four));
        assertEquals(4096, charge.required(load(64, 25, 1)));
        assertEquals(10752, charge.required(load(384, 14, 2)));
        assertEquals(0, charge.required(load(0, 0, 0)));
        assertEquals(512L * Integer.MAX_VALUE * 64, charge.required(load(512, Integer.MAX_VALUE, 64)));
    }

    @Test
    public void wholeCyclesWithoutIncomingPower() {
        Lane four = load(64, 25, 4);
        BatchPower.Charge full = BatchPower.Charge.of(32768, 32768, 4096);
        assertEquals(0, full.fundedItems(load(0, 0, 0)));
        assertEquals(
            0,
            BatchPower.Charge.of(4095, 32768, 4096)
                .fundedCycles(four));
        assertEquals(
            1,
            BatchPower.Charge.of(4096, 32768, 4096)
                .fundedCycles(four));
        assertEquals(
            3,
            BatchPower.Charge.of(8895, 32768, 4096)
                .fundedCycles(four));
        assertEquals(
            4,
            BatchPower.Charge.of(8896, 32768, 4096)
                .fundedCycles(four));
        assertEquals(4, full.fundedCycles(four));
        assertEquals(6, full.fundedCycles(load(384, 14, 64)));
        assertEquals(0, full.fundedCycles(load(512, Integer.MAX_VALUE, 64)));
    }

    @Test
    public void wholeBatchesRespectLastStartAndRecipeCost() {
        BatchPower.Charge full = BatchPower.Charge.of(32768, 32768, 4096);
        assertEquals(4, full.batches(2, 3200, 5));
        assertEquals(3, full.batches(2, 3200, 3));
        assertEquals(1, full.batches(3, 6400, 3));
        assertEquals(0, full.batches(1, 512L * Integer.MAX_VALUE, 64));
        assertEquals(
            0,
            BatchPower.Charge.of(7295, 32768, 4096)
                .batches(2, 3200, 3));
        assertEquals(
            1,
            BatchPower.Charge.of(7296, 32768, 4096)
                .batches(2, 3200, 3));
        assertEquals(
            0,
            BatchPower.Charge.of(19199, 32768, 4096)
                .batches(3, 6400, 3));
        assertEquals(
            1,
            BatchPower.Charge.of(19200, 32768, 4096)
                .batches(3, 6400, 3));
    }

    private static void charge(PacketBuffer buf, int stored) {
        buf.writeShort(stored)
            .writeShort(32768)
            .writeShort(4096);
    }

    @Test
    public void receiverRequiresBothChargesInTheSameUpdate() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int stored : new int[] { 1, 2, 3, 4 }) charge(buf, stored);
            for (int i = 0; i < 24; i++) {
                buf.setIndex(0, i);
                assertNull(BatchPower.Reading.read(2, buf));
            }
            buf.setIndex(0, 24);
            assertNull(BatchPower.Reading.read(1, buf));
            assertNull(BatchPower.Reading.read(3, buf));
            BatchPower.Reading both = BatchPower.Reading.read(2, buf);
            assertEquals(1, both.local.press.stored);
            assertEquals(2, both.local.mill.stored);
            assertEquals(3, both.receiver.press.stored);
            assertEquals(4, both.receiver.mill.stored);
            buf.setIndex(0, 12);
            assertNull(BatchPower.Reading.read(1, buf).receiver);
            buf.setIndex(0, 24);
            buf.setShort(22, 0);
            assertNull(BatchPower.Reading.read(2, buf));
            buf.setIndex(0, 24);
            buf.setShort(22, 4096);
            buf.setShort(0, 32769);
            assertNull(BatchPower.Reading.read(2, buf));
            buf.setIndex(0, 24);
            buf.setShort(0, 1);
            buf.writeByte(0);
            assertNull(BatchPower.Reading.read(2, buf));
        } finally {
            buf.release();
        }
    }

    @Test
    public void receiverNeverPoolsEnergyAndIncludesTheLastStart() {
        FabricationPlan job = new FabricationPlan(new Pos(0, 0, 64, 0));
        job.lanes[0] = load(384, 56, 1);
        job.lanes[1] = load(64, 25, 4);
        StageWork work = new StageWork(job);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            charge(buf, 32768);
            charge(buf, 8895);
            BatchPower.Sample shortMill = BatchPower.Sample.read(buf);
            assertFalse(work.coveredBy(shortMill));
            assertEquals(3, shortMill.mill.fundedCycles(work.draws, work.perCycle(1)));
            buf.clear();
            charge(buf, 21503);
            charge(buf, 32768);
            assertFalse(work.coveredBy(BatchPower.Sample.read(buf)));
            buf.clear();
            charge(buf, 21504);
            charge(buf, 8896);
            assertTrue(work.coveredBy(BatchPower.Sample.read(buf)));
            job.lanes[1] = load(512, Integer.MAX_VALUE, 64);
            StageWork large = new StageWork(job);
            assertEquals(512L * Integer.MAX_VALUE * 64, shortMill.mill.required(large.draws, large.perCycle(1)));
        } finally {
            buf.release();
        }
    }

    @Test
    public void unsignedHVCapacityAndExactPacket() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeShort(32768)
                .writeShort(32768)
                .writeShort(4096);
            assertNull(BatchPower.Sample.read(buf));
            buf.writeShort(8895)
                .writeShort(32768)
                .writeShort(4096);
            BatchPower.Sample sample = BatchPower.Sample.read(buf);
            assertEquals(32768, sample.press.stored);
            assertEquals(8895, sample.mill.stored);
            buf.clear();
            sample.write(buf);
            buf.writeByte(0);
            assertNull(BatchPower.Sample.read(buf));
            buf.setIndex(0, 12);
            buf.setShort(6, 32769);
            assertNull(BatchPower.Sample.read(buf));
            assertNull(BatchPower.Charge.of(0, 65536, 4096));
            assertNull(BatchPower.Charge.of(100, 100, 101));
            assertNull(BatchPower.Charge.of(0, 32768, 0));
        } finally {
            buf.release();
        }
    }
}
