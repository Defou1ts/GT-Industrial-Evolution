package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import net.minecraft.network.PacketBuffer;

import org.junit.Test;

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
