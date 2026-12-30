package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import io.netty.buffer.Unpooled;

public final class BathQuoteTest {

    @Test
    public void selectionNeverExtendsOrClampsTheSourceStack() {
        for (int stock = 0; stock <= 65; stock++) {
            for (int count = -1; count <= 65; count++) {
                assertEquals(stock <= 64 && count >= 1 && count <= stock, BathQuote.validCount(count, stock));
            }
        }
        assertEquals(false, BathQuote.validCount(255, 64));
    }

    @Test
    public void completeByDefaultAndPartialOnlyForTheReviewedShortage() {
        assertEquals(0, BathQuote.operations(16, 1250, 125, 64, false));
        assertEquals(10, BathQuote.operations(16, 1250, 125, 64, true));
        assertEquals(16, BathQuote.operations(16, 2000, 125, 64, false));
        assertEquals(0, BathQuote.operations(16, 2000, 125, 64, true));
        assertEquals(0, BathQuote.operations(8, 1500, 250, 64, false));
        assertEquals(6, BathQuote.operations(8, 1500, 250, 64, true));
        assertEquals(0, BathQuote.operations(8, 249, 250, 64, true));
        assertEquals(6, BathQuote.operations(8, 1749, 250, 64, true));
    }

    @Test
    public void existingFluidCoversWholeOperationsBeforeAnyTopUp() {
        assertEquals(0, BathQuote.operations(16, 500L + 750, 125, 64, false));
        assertEquals(10, BathQuote.operations(16, 500L + 750, 125, 64, true));
        assertEquals(750, BathQuote.draw(10, 125, 500));
        assertEquals(1500, BathQuote.draw(16, 125, 500));
        assertEquals(0, BathQuote.draw(16, 125, 2100));
        assertEquals(1, BathQuote.draw(8, 250, 1999));
        assertEquals(16, BathQuote.operations(16, (long) Integer.MAX_VALUE + 500, 125, 64, false));
    }

    @Test
    public void outputAndWaterLimitTheSameLotWithoutImplicitSplitting() {
        assertEquals(16, BathQuote.operations(16, 2000, 125, 16, false));
        assertEquals(0, BathQuote.operations(16, 2000, 125, 16, true));
        assertEquals(0, BathQuote.operations(16, 2000, 125, 15, false));
        assertEquals(15, BathQuote.operations(16, 2000, 125, 15, true));
        assertEquals(10, BathQuote.operations(16, 1250, 125, 15, true));
        assertEquals(7, BathQuote.operations(16, 1250, 125, 7, true));
        for (int room : new int[] { -1, 0, 65 }) {
            assertEquals(0, BathQuote.operations(16, 2000, 125, room, false));
            assertEquals(0, BathQuote.operations(16, 2000, 125, room, true));
        }
    }

    @Test
    public void tankLimitCannotBeBypassedByPartialPermissionOrExtraSupply() {
        for (int cost : new int[] { 1, 500, 501, 999, 1000, 1001, 32000, 32001, Integer.MAX_VALUE }) {
            for (int n = 1; n <= 64; n++) {
                int expected = (long) n * cost <= 32000 ? n : 0;
                assertEquals(expected, BathQuote.operations(n, Integer.MAX_VALUE, cost, 64, false));
                assertEquals(0, BathQuote.operations(n, Integer.MAX_VALUE, cost, 64, true));
                assertEquals(expected > 1 ? 1 : 0, BathQuote.operations(n, cost, cost, 64, true));
            }
        }
        assertEquals(0, BathQuote.bathLimit(-1));
        assertEquals(0, BathQuote.bathLimit(0));
        assertEquals(32, BathQuote.bathLimit(1000));
    }

    @Test
    public void invalidCapacityAndOverflowFailClosed() {
        for (boolean partial : new boolean[] { true, false }) {
            assertEquals(0, BathQuote.operations(65, 10000, 125, 64, partial));
            assertEquals(0, BathQuote.operations(1, 0, 100, 64, partial));
            assertEquals(0, BathQuote.operations(1, 1000, 0, 64, partial));
            assertEquals(0, BathQuote.operations(64, Integer.MAX_VALUE, Integer.MAX_VALUE, 64, partial));
            assertEquals(0, BathQuote.operations(33, 30000, 1000, 64, partial));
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
