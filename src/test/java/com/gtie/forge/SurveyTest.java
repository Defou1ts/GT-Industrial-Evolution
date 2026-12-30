package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class SurveyTest {

    @Test
    public void rejectBeforeReadingWorld() {
        Pos a = new Pos(0, 0, 0, 0);
        for (Pos b : new Pos[] { new Pos(1, 0, 0, 0), new Pos(0, 32, 0, 0), new Pos(0, 31, 8, 31), new Pos(0, 0, 16, 0),
            new Pos(0, 0, -1, 0), new Pos(0, Integer.MAX_VALUE, 0, Integer.MIN_VALUE) })
            assertNull(Survey.capture(a, b, null));
        assertNull(Survey.capture(new Pos(0, Integer.MIN_VALUE, 0, 0), new Pos(0, Integer.MAX_VALUE, 0, 0), null));
    }

    @Test
    public void shopFloorNeverExposesPartialAir() {
        Survey.Scan scan = Survey.begin(new Pos(0, 15, 8, 15), new Pos(0, -16, 1, -16));
        for (int tick = 1; tick < 32; tick++) {
            assertNull(scan.advance(pos -> Cell.PRIVATE, 256));
            assertEquals(8192 - 256 * tick, scan.remaining());
        }
        Survey page = scan.advance(pos -> Cell.UNKNOWN, 256);
        assertEquals(Cell.PRIVATE, page.at(31, 7, 23));
        assertEquals(Cell.UNKNOWN, page.at(31, 7, 31));
        assertNull(PlatformDraft.local(page, 0, 0, 0, 17, 1));
        assertEquals(16, PlatformDraft.local(page, 16, 0, 16, 16, 16).width);
    }

    @Test
    public void resurveyCarriesOnlyAnExactCursorAlongsideAFreshPage() {
        Pos low = new Pos(-1, -16, 70, -1), high = new Pos(-1, -9, 74, 8);
        Survey prior = Survey.capture(low, high, p -> Cell.ACTIVE);
        Survey.Scan scan = Survey.begin(high, low);
        org.junit.Assert.assertTrue(scan.sameBounds(prior));
        org.junit.Assert.assertFalse(
            Survey.begin(low, new Pos(-1, -9, 74, 7))
                .sameBounds(prior));
        assertNull(scan.advance(p -> Cell.PRIVATE, 256));
        Survey page = scan.advance(p -> Cell.UNKNOWN, 256);
        assertEquals(Cell.ACTIVE, prior.at(0, 0, 0));
        PacketBuffer out = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(out);
            int n = out.writerIndex();
            assertNull(Survey.Window.read(out).cursor);
            out.readerIndex(0);
            out.writeByte(1);
            for (int i = 0; i < CampusMePin.WORDS; i++) out.writeInt(i);
            assertEquals(n + 117, out.readableBytes());
            Survey.Window result = Survey.Window.read(out);
            assertEquals(Cell.PRIVATE, result.page.at(0, 0, 0));
            assertEquals(Cell.UNKNOWN, result.page.at(7, 4, 9));
            assertEquals(28, result.cursor[28]);
            org.junit.Assert.assertTrue(result.all);
            assertEquals(0, out.readableBytes());
            out.readerIndex(0);
            out.setByte(n, 2);
            assertNull(Survey.Window.read(out));
            out.readerIndex(0);
            out.setByte(n, 0);
            out.writerIndex(n + 116);
            assertNull(Survey.Window.read(out));
        } finally {
            out.release();
        }
    }

    @Test
    public void reversedCornersAndOneBoundedPage() {
        Pos min = new Pos(-1, -16, 252, -2);
        Survey page = Survey.capture(
            new Pos(-1, -1, 255, 13),
            min,
            p -> p.x == -4 && p.y == 253 && p.z == 0 ? Cell.ACTIVE : p.x == -2 ? Cell.UNKNOWN : Cell.PRIVATE);
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buffer);
            assertEquals(1043, buffer.readableBytes());
            Survey copy = Survey.read(buffer);
            assertEquals(min, copy.origin);
            assertEquals(Cell.ACTIVE, copy.at(12, 1, 2));
            assertEquals(Cell.UNKNOWN, copy.at(14, 3, 15));
            assertEquals(Cell.PRIVATE, copy.at(15, 3, 15));
        } finally {
            buffer.release();
        }
    }

    @Test
    public void malformedPagesStayClosed() {
        Pos a = new Pos(0, 0, 0, 0);
        Survey page = Survey.capture(a, a, p -> Cell.ACTIVE);
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            assertNull(Survey.read(buffer));
            page.write(buffer);
            buffer.setByte(19, 255);
            assertNull(Survey.read(buffer));
            buffer.clear();
            page.write(buffer);
            buffer.setByte(17, 0);
            assertNull(Survey.read(buffer));
            buffer.clear();
            page.write(buffer);
            buffer.writeByte(1);
            assertNull(Survey.read(buffer));
        } finally {
            buffer.release();
        }
    }
}
