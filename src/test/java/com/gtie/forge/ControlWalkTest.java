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

public final class ControlWalkTest {

    private static final Pos FIRST = new Pos(0, 0, 0, 0), LAST = new Pos(0, 7, 3, 5);
    private final Survey open = Survey.capture(FIRST, LAST, ControlWalkTest::road);
    private final PlatformDraft plan = PlatformDraft.local(open, 1, 0, 1, 6, 4)
        .withStyle(65);

    private static Cell road(Pos p) {
        return (p.x == 0 || p.x == 7) && p.y == 0 && (p.z == 2 || p.z == 3) ? Cell.EARTH : Cell.AIR;
    }

    private WorkshopBay.Bill at(int x, int y, int z, Cell cell) {
        Survey page = Survey.capture(FIRST, LAST, p -> p.x == x && p.y == y && p.z == z ? cell : road(p));
        return new WorkshopBay.Bill(page, plan, null);
    }

    @Test
    public void futureHardwareCountsOnceAndCableSpaceBelongsBehindIt() {
        WorkshopBay.Bill bill = new WorkshopBay.Bill(open, plan, null);
        assertTrue(bill.clear());
        assertEquals(54, bill.add);
        assertEquals(1, bill.needs[Cell.TERMINAL.ordinal()]);
        assertEquals(4, bill.needs[Cell.HEDGE.ordinal()]);
        assertEquals(23, bill.needs[Cell.QUARTZ.ordinal()]);
        assertEquals(9, bill.needs[Cell.BLUE_GLASS.ordinal()]);
        assertEquals(2, bill.needs[Cell.GLOW.ordinal()]);
        assertEquals(4, bill.needs[Cell.CYAN.ordinal()]);
        assertEquals(11, bill.needs[Cell.PAVING.ordinal()]);
        Survey wired = Survey.capture(
            FIRST,
            LAST,
            p -> p.x == 5 && p.y == 1 && p.z >= 4 ? p.z == 4 ? Cell.TERMINAL : Cell.CABLE : road(p));
        WorkshopBay.Bill existing = new WorkshopBay.Bill(wired, plan, null);
        assertTrue(existing.clear());
        assertEquals(53, existing.add);
        assertEquals(1, existing.done);
        assertEquals(0, existing.needs[Cell.TERMINAL.ordinal()]);
        assertFalse(new WorkshopBay.Bill(wired, plan.withStyle(73), null).clear());
        assertFalse(at(4, 1, 5, Cell.CABLE).clear());
        assertFalse(at(5, 2, 5, Cell.CABLE).clear());
        assertEquals("closer", at(5, 1, 4, Cell.NETWORK).reason);
        assertFalse(at(5, 1, 4, Cell.CABLE).clear());
    }

    @Test
    public void bothEndsSightlineAndAllLanesStayAccessible() {
        for (int x : new int[] { 0, 7 }) {
            assertEquals("gap", at(x, 0, 2, Cell.AIR).reason);
            assertEquals("approach", at(x, 2, 3, Cell.BLOCK).reason);
        }
        assertEquals("clearance", at(5, 1, 3, Cell.HEDGE).reason);
        assertEquals("clearance", at(3, 2, 2, Cell.BLOCK).reason);
        assertEquals("obstacle", at(5, 2, 1, Cell.BRICK).reason);
        assertFalse(at(1, 1, 1, Cell.BLOCK).clear());
        assertEquals(1, at(1, 1, 1, Cell.HEDGE).done);
        for (Cell state : new Cell[] { Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.PRIVATE }) {
            assertEquals("unread", at(5, 1, 4, state).reason);
            assertFalse(at(5, 1, 5, state).clear());
            assertFalse(plan.unchanged(open, p -> p.x == 5 && p.y == 1 && p.z == 4 ? state : road(p), false));
        }
        assertFalse(plan.unchanged(open, p -> p.x == 5 && p.y == 1 && p.z == 4 ? Cell.TERMINAL : road(p), false));
    }

    @Test
    public void portsAndExpansionRemainProtected() {
        Survey edge = Survey.begin(FIRST, new Pos(0, 7, 3, 6))
            .sample(
                p -> p.x == 5 && p.z == 6 && p.y == 1 ? MachineFaces.encode(
                    Cell.ACTIVE,
                    net.minecraftforge.common.util.ForgeDirection.NORTH,
                    net.minecraftforge.common.util.ForgeDirection.SOUTH) : road(p).ordinal(),
                256);
        WorkshopBay.Bill blocked = new WorkshopBay.Bill(edge, plan, null);
        assertFalse(blocked.clear());
        assertEquals(1, blocked.ports);
        NBTTagCompound data = new NBTTagCompound();
        PlatformDraft reserve = PlatformDraft.local(open, 3, 3, 2, 1, 1);
        assertTrue(
            SiteReservations.read(data)
                .update(data, reserve, false));
        assertTrue(
            reserve.same(
                SiteReservations.read(data)
                    .intersecting(plan)));
    }

    @Test
    public void allStylesHaveAThroughRoadAndBoundedRechecks() {
        Survey full = Survey
            .capture(FIRST, new Pos(0, 18, 5, 9), p -> p.y == 1 && (p.x == 1 || p.x == 17) ? Cell.EARTH : Cell.AIR);
        for (int style = 65; style <= 80; style++) {
            PlatformDraft large = PlatformDraft.local(full, 2, 1, 2, 15, 6)
                .withStyle(style);
            assertTrue(large.same(PlatformDraft.decode(large.encode())));
            int rear = style <= 72 ? 5 : 0;
            assertEquals(Cell.TERMINAL, large.bay.target(large, 13, 1, rear));
            assertEquals(large.bay.window, large.bay.target(large, 13, 2, 5 - rear));
            for (int x = 0; x < 15; x++) for (int z = 1; z <= 4; z++) for (int y = 1; y < 3; y++) {
                assertEquals(Cell.AIR, large.bay.target(large, x, y, z));
            }
            AtomicInteger reads = new AtomicInteger();
            assertTrue(large.recheck(full, p -> {
                reads.incrementAndGet();
                return full.code(p.x, p.y, p.z);
            }, false));
            assertEquals(892, reads.get());
            assertFalse(large.canGrade(full));
        }
    }

    @Test
    public void legacySlotsAndVersionFiveStayDistinct() {
        PlatformDraft old = plan.withStyle(41);
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(old.save(data, PlatformDraft.EMPTY));
        assertTrue(
            PlatformBook.read(data)
                .store(data, 0, "Bridge", old));
        assertTrue(plan.save(data, old));
        assertFalse(old.save(data, old));
        assertTrue(
            PlatformBook.read(data)
                .store(data, 1, "Пост", plan));
        assertTrue(plan.same(PlatformDraft.read(data)));
        PacketBuffer wire = new PacketBuffer(Unpooled.buffer());
        try {
            PlatformBook.read(data)
                .write(wire);
            int n = wire.readableBytes();
            PlatformBook book = PlatformBook.decode(wire);
            assertTrue(old.same(book.plan(0)));
            assertTrue(plan.same(book.plan(1)));
            for (int i = 1; i < n; i++) {
                wire.setIndex(0, i);
                assertNull(PlatformBook.decode(wire));
            }
        } finally {
            wire.release();
        }
        for (int[] edit : new int[][] { { 0, 3 }, { 0, 4 }, { 0, 6 }, { 8, 41 }, { 8, 64 }, { 8, 81 }, { 8, 0 },
            { 5, 3 }, { 6, 3 }, { 3, 253 } }) {
            int[] raw = plan.encode();
            raw[edit[0]] = edit[1];
            assertNull(PlatformDraft.decode(raw));
        }
    }
}
