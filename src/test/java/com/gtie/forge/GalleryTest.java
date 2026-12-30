package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class GalleryTest {

    private final Pos first = new Pos(0, 0, 0, 0), last = new Pos(0, 7, 3, 5);
    private final Survey page = Survey.capture(first, last, GalleryTest::existing);
    private final PlatformDraft flat = PlatformDraft.local(page, 1, 0, 1, 6, 3);
    private final PlatformDraft bridge = flat.withStyle(Gallery.FIRST);
    private final PlatformDraft service = PlatformDraft.local(page, 1, 0, 1, 6, 4)
        .withStyle(41);

    private static Cell existing(Pos p) {
        boolean end = p.x == 0 || p.x == 7;
        if (p.y == 0 && (end && p.z == 2 || !end && p.z == 5)) return Cell.EARTH;
        return Cell.AIR;
    }

    private WorkshopBay.Bill bill(PlatformDraft plan, int x, int y, int z, Cell cell) {
        Survey edited = Survey.capture(first, last, p -> p.x == x && p.y == y && p.z == z ? cell : existing(p));
        return new WorkshopBay.Bill(edited, plan, null);
    }

    @Test
    public void crossingHasTwoApproachesStairsClearanceAndTransparentGuards() {
        WorkshopBay.Bill quote = new WorkshopBay.Bill(page, bridge, null);
        assertTrue(quote.clear());
        assertEquals(48, quote.add);
        assertEquals(4, quote.needs[Cell.PAVING.ordinal()]);
        assertEquals(12, quote.needs[Cell.QUARTZ.ordinal()]);
        assertEquals(26, quote.needs[Cell.BLUE_GLASS.ordinal()]);
        assertEquals(4, quote.needs[Cell.GLOW.ordinal()]);
        assertEquals(1, quote.needs[Cell.STEPS_EAST.ordinal()]);
        assertEquals(1, quote.needs[Cell.STEPS_WEST.ordinal()]);
        for (int x = 0; x < 6; x++) {
            int floor = x == 0 || x == 5 ? 0 : 1;
            for (int y = floor + 1; y <= floor + 2; y++) {
                assertEquals(Cell.AIR, bridge.bay.target(bridge, x, y, 1));
                assertEquals(Cell.BLUE_GLASS, bridge.bay.target(bridge, x, y, 0));
                assertEquals(Cell.BLUE_GLASS, bridge.bay.target(bridge, x, y, 2));
                assertFalse(bill(bridge, x + 1, y, 2, Cell.BLOCK).clear());
            }
        }
        for (int x : new int[] { 0, 7 }) {
            assertEquals("gap", bill(bridge, x, 0, 2, Cell.AIR).reason);
            assertFalse(bill(bridge, x, 1, 2, Cell.BLOCK).clear());
            assertFalse(bill(bridge, x, 0, 2, Cell.UNKNOWN).clear());
        }
    }

    @Test
    public void onlyTheCorrectFlightIsCredited() {
        assertEquals(1, bill(bridge, 2, 1, 2, Cell.STEPS_EAST).done);
        assertEquals(47, bill(bridge, 5, 1, 2, Cell.STEPS_WEST).add);
        assertEquals("east", bill(bridge, 2, 1, 2, Cell.STEPS_WEST).reason);
        assertEquals("west", bill(bridge, 5, 1, 2, Cell.BLOCK).reason);
        assertFalse(bill(bridge, 5, 1, 2, Cell.PRIVATE).clear());
        assertFalse(bill(bridge, 2, 1, 2, Cell.UNSUPPORTED).clear());
        assertFalse(
            bridge.unchanged(page, p -> p.x == 5 && p.y == 1 && p.z == 2 ? Cell.STEPS_WEST : existing(p), false));
    }

    @Test
    public void serviceChannelHasIndependentAccessAndTwoShafts() {
        WorkshopBay.Bill quote = new WorkshopBay.Bill(page, service, null);
        assertTrue(quote.clear());
        assertEquals(52, quote.add);
        for (int x = 1; x <= 6; x++) {
            assertEquals("duct", bill(service, x, 0, 4, Cell.BLOCK).reason);
            assertEquals("gap", bill(service, x, 0, 5, Cell.AIR).reason);
            assertFalse(bill(service, x, 2, 5, Cell.ACTIVE).clear());
            assertEquals(Cell.BLUE_GLASS, service.bay.target(service, x - 1, 2, 2));
            if (x == 2 || x == 5) {
                for (int y = 0; y < 4; y++) assertEquals("duct", bill(service, x, y, 4, Cell.BRICK).reason);
            } else assertEquals(Cell.QUARTZ, service.bay.target(service, x - 1, 1, 3));
        }
        NBTTagCompound data = new NBTTagCompound();
        PlatformDraft strip = PlatformDraft.local(page, 2, 0, 4, 1, 1);
        assertTrue(
            SiteReservations.read(data)
                .update(data, strip, false));
        assertNull(
            SiteReservations.read(data)
                .intersecting(bridge));
        assertTrue(
            strip.same(
                SiteReservations.read(data)
                    .intersecting(service)));
    }

    @Test
    public void mixedBookAndWireRejectTruncationAndAmbiguousStyles() {
        NBTTagCompound data = new NBTTagCompound();
        PlatformDraft old = flat.withStyle(1);
        assertTrue(old.save(data, PlatformDraft.EMPTY));
        assertTrue(
            PlatformBook.read(data)
                .store(data, 0, "Old", old));
        assertTrue(service.save(data, old));
        assertFalse(bridge.save(data, old));
        assertTrue(
            PlatformBook.read(data)
                .store(data, 1, "New", service));
        assertTrue(service.same(PlatformDraft.read(data)));
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            PlatformBook.read(data)
                .write(buffer);
            int n = buffer.readableBytes();
            PlatformBook book = PlatformBook.decode(buffer);
            assertTrue(old.same(book.plan(0)));
            assertTrue(service.same(book.plan(1)));
            for (int length = 1; length < n; length++) {
                buffer.setIndex(0, length);
                assertNull(PlatformBook.decode(buffer));
            }
        } finally {
            buffer.release();
        }
        for (int[] edit : new int[][] { { 0, 3 }, { 0, 5 }, { 8, 1 }, { 8, 17 }, { 8, 49 }, { 8, 0 }, { 6, 3 },
            { 5, 3 }, { 3, 253 } }) {
            int[] raw = service.encode();
            raw[edit[0]] = edit[1];
            assertNull(PlatformDraft.decode(raw));
        }
    }

    @Test
    public void allGalleryPalettesHaveBoundedReadsAndAnOpenPath() {
        Survey full = Survey.capture(
            first,
            new Pos(0, 18, 5, 9),
            p -> p.y == 1 && (p.x == 1 || p.x == 17 || p.z == 8) ? Cell.EARTH : Cell.AIR);
        for (int style = 33; style <= 48; style++) {
            int depth = style <= 40 ? 5 : 6;
            PlatformDraft plan = PlatformDraft.local(full, 2, 1, 2, 15, depth)
                .withStyle(style);
            assertTrue(plan.same(PlatformDraft.decode(plan.encode())));
            AtomicInteger calls = new AtomicInteger();
            assertTrue(plan.recheck(full, p -> {
                calls.incrementAndGet();
                return full.code(p.x, p.y, p.z);
            }, false));
            assertTrue(calls.get() <= 892);
            assertFalse(plan.canGrade(full));
            assertEquals(4, Gallery.rail(plan));
        }
    }
}
