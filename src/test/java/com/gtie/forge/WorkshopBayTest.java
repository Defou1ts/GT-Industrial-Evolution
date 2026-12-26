package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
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

public final class WorkshopBayTest {

    private final Pos first = new Pos(0, 10, 64, 100), last = new Pos(0, 17, 67, 103);
    private final Survey empty = Survey.capture(first, last, p -> Cell.AIR);
    private final PlatformDraft flat = PlatformDraft.local(empty, 1, 0, 1, 6, 2);
    private final PlatformDraft pair = flat.withStyle(1);

    @Test
    public void matchingBlocksAreNotChargedAndEndsStayOpen() {
        Survey floor = Survey.capture(first, last, p -> p.x == 11 && p.y == 64 && p.z == 102 ? Cell.PAVING : Cell.AIR);
        WorkshopBay.Bill bill = new WorkshopBay.Bill(floor, pair, null);
        assertTrue(bill.clear());
        assertEquals(35, bill.add);
        assertEquals(1, bill.done);
        assertEquals(11, bill.needs[Cell.PAVING.ordinal()]);
        assertEquals(16, bill.needs[Cell.QUARTZ.ordinal()]);
        assertEquals(4, bill.needs[Cell.BLUE_GLASS.ordinal()]);
        assertEquals(2, bill.needs[Cell.CYAN.ordinal()]);
        assertEquals(2, bill.needs[Cell.GLOW.ordinal()]);
        for (int x = 0; x < 6; x++) for (int y = 1; y <= 2; y++) assertEquals(Cell.AIR, pair.bay.target(pair, x, y, 1));
        PlatformDraft industrial = flat.withStyle(16);
        bill = new WorkshopBay.Bill(empty, industrial, null);
        assertEquals(36, bill.add);
        assertEquals(4, bill.needs[Cell.GLASS.ordinal()]);
        assertEquals(14, bill.needs[Cell.BRICK.ordinal()]);
        assertEquals(4, bill.needs[Cell.GLOW.ordinal()]);
        assertEquals(2, bill.needs[Cell.YELLOW.ordinal()]);
        assertEquals(Cell.AIR, industrial.bay.target(industrial, 1, 1, 0));
        assertEquals(Cell.GLASS, industrial.bay.target(industrial, 1, 1, 1));
    }

    @Test
    public void rejectBlockedAisleMarginsRoofAndStaleOrPrivateVolumes() {
        AtomicInteger reads = new AtomicInteger();
        assertTrue(pair.unchanged(empty, p -> {
            reads.incrementAndGet();
            return Cell.AIR;
        }, false));
        assertEquals(8 * 4 * 4, reads.get());
        for (Pos at : new Pos[] { new Pos(0, 13, 65, 102), new Pos(0, 17, 65, 102), new Pos(0, 11, 67, 101),
            new Pos(0, 10, 64, 102) }) {
            for (Cell cell : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED, Cell.ACTIVE, Cell.IDLE,
                Cell.BLOCK, Cell.NETWORK }) {
                Survey changed = Survey.capture(first, last, p -> p.equals(at) ? cell : Cell.AIR);
                assertFalse(new WorkshopBay.Bill(changed, pair, null).clear());
                assertFalse(pair.unchanged(empty, p -> p.equals(at) ? cell : Cell.AIR, false));
                assertFalse(pair.unchanged(changed, p -> p.equals(at) ? cell : Cell.AIR, true));
            }
        }
        assertFalse(
            PlatformDraft.local(empty, 0, 0, 1, 6, 2)
                .withStyle(1)
                .unchanged(empty, p -> Cell.AIR, false));
        assertFalse(
            PlatformDraft.local(empty, 1, 1, 1, 6, 2)
                .withStyle(1)
                .unchanged(empty, p -> Cell.AIR, false));
    }

    @Test
    public void oldDraftAndBothCopiesSurviveRestartAndBoundedWire() {
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(flat.save(data, PlatformDraft.EMPTY));
        assertTrue(
            PlatformBook.read(data)
                .store(data, 0, "First", flat));
        assertTrue(pair.save(data, flat));
        assertTrue(
            PlatformBook.read(data)
                .store(data, 1, "Second", pair));
        assertTrue(SiteReservations.EMPTY.update(data, pair, false));
        NBTTagCompound copy = (NBTTagCompound) data.copy();
        assertTrue(pair.same(PlatformDraft.read(copy)));
        assertTrue(
            flat.same(
                SiteReservations.read(copy)
                    .intersecting(pair)));
        assertFalse(pair.same(flat));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            PlatformBook.read(copy)
                .write(buf);
            int end = buf.readableBytes();
            PlatformBook decoded = PlatformBook.decode(buf);
            assertTrue(
                decoded.plan(0)
                    .same(flat));
            assertTrue(
                decoded.plan(1)
                    .same(pair));
            buf.setIndex(0, end - 1);
            assertNull(PlatformBook.decode(buf));
        } finally {
            buf.release();
        }
    }

    @Test
    public void onlyKnownRolesAndDimensionsRoundTrip() {
        for (int style = 1; style <= 16; style++) for (PlatformDraft.Finish floor : PlatformDraft.Finish.values()) {
            PlatformDraft p = flat.withFinish(floor)
                .withStyle(style);
            assertTrue(p.same(PlatformDraft.decode(p.encode())));
            assertArrayEquals(
                flat.withFinish(floor)
                    .encode(),
                p.withStyle(0)
                    .encode());
        }
        for (int[] invalid : new int[][] { { 8, 0 }, { 8, 17 }, { 7, 3 }, { 5, 4 }, { 6, 1 }, { 6, 7 }, { 3, 253 },
            { 0, 4 } }) {
            int[] raw = pair.encode();
            raw[invalid[0]] = invalid[1];
            assertNull(PlatformDraft.decode(raw));
        }
    }
}
