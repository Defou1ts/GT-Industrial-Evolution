package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import io.netty.buffer.Unpooled;

public final class BathQuoteTest {

    @Test
    public void completeByDefaultAndPartialOnlyForTheReviewedShortage() {
        assertEquals(0, BathQuote.operations(16, 1250, 125, false));
        assertEquals(10, BathQuote.operations(16, 1250, 125, true));
        assertEquals(16, BathQuote.operations(16, 2000, 125, false));
        assertEquals(0, BathQuote.operations(16, 2000, 125, true));
        assertEquals(0, BathQuote.operations(8, 1500, 250, false));
        assertEquals(6, BathQuote.operations(8, 1500, 250, true));
        assertEquals(0, BathQuote.operations(8, 249, 250, true));
        assertEquals(6, BathQuote.operations(8, 1749, 250, true));
    }

    @Test
    public void existingFluidCoversWholeOperationsBeforeAnyTopUp() {
        assertEquals(0, BathQuote.operations(16, 500L + 750, 125, false));
        assertEquals(10, BathQuote.operations(16, 500L + 750, 125, true));
        assertEquals(750, BathQuote.draw(10, 125, 500));
        assertEquals(1500, BathQuote.draw(16, 125, 500));
        assertEquals(0, BathQuote.draw(16, 125, 2100));
        assertEquals(1, BathQuote.draw(8, 250, 1999));
        assertEquals(16, BathQuote.operations(16, (long) Integer.MAX_VALUE + 500, 125, false));
    }

    @Test
    public void invalidCapacityAndOverflowFailClosed() {
        for (boolean partial : new boolean[] { true, false }) {
            assertEquals(0, BathQuote.operations(65, 10000, 125, partial));
            assertEquals(0, BathQuote.operations(1, 0, 100, partial));
            assertEquals(0, BathQuote.operations(1, 1000, 0, partial));
            assertEquals(0, BathQuote.operations(64, Integer.MAX_VALUE, Integer.MAX_VALUE, partial));
            assertEquals(0, BathQuote.operations(33, 30000, 1000, partial));
        }
    }

    @Test
    public void incompleteOrOversizeFluidIdentityIsInvalid() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeZero(12)
                .writeInt(1000)
                .writeInt(125)
                .writeByte(97)
                .writeZero(97);
            for (int n = 0; n <= buf.capacity() && n <= 118; n++) {
                buf.setIndex(0, n);
                assertNull(BathQuote.read(buf, 0));
            }
        } finally {
            buf.release();
        }
    }
}
