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
import com.gtie.forge.CampusDeck.Edge;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusDeck.Result;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusDeckTest {

    private static final CampusPlan INITIAL = CampusPlan.start(pos(0, 80, 0));
    private static final CampusFloors LEVELS = CampusFloors.EMPTY.edit(0, "Shop", 80, 5);
    private static final CampusPlan PLAN = INITIAL.attach(page(80, Cell.PAVING), "Mill", LEVELS);

    private static Pos pos(int x, int y, int z) {
        return new Pos(0, x, y, z);
    }

    private static Survey page(int y, Cell obstacle) {
        return Survey.capture(
            pos(-3, 79, 20),
            pos(2, 82, 23),
            p -> p.x == -1 && p.z == 21 && p.y == y ? obstacle : p.y == 79 ? Cell.EARTH : Cell.AIR);
    }

    private static int sample(Survey page, Pos p) {
        return page.code(p.x - page.origin.x, p.y - page.origin.y, p.z - page.origin.z);
    }

    private static CampusDeck fit(Survey page) {
        return CampusDeck.fit(PLAN, page, 0, null, Finish.COBBLE);
    }

    private static Result review(Survey page) {
        return fit(page).review(PLAN, page, SiteReservations.EMPTY, p -> sample(page, p));
    }

    @Test
    public void seamAcrossZeroCreditsEachCellOnceOnTheRestoredFloor() {
        Survey page = page(80, Cell.PAVING);
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(INITIAL.store(data, PLAN));
        CampusPlan loaded = CampusPlan.read(data, null);
        assertTrue(PLAN.current(data));
        CampusDeck strip = fit(page);
        assertTrue(strip.same(new CampusDeck(0, Edge.SOUTH, 3, 4, Finish.COBBLE)));
        assertEquals("D6", CampusPlan.label(strip.sector(0)));
        assertEquals("E6", CampusPlan.label(strip.sector(3)));
        assertEquals(2, strip.split());
        assertEquals(-2, strip.draft(loaded, page).corner.x);
        AtomicInteger sampled = new AtomicInteger();
        Result r = strip.review(loaded, page, SiteReservations.EMPTY, p -> {
            sampled.incrementAndGet();
            return sample(page, p);
        });
        assertEquals(96, sampled.get());
        assertEquals(Issue.CLEAR, r.issue);
        assertEquals(4, r.installed);
        assertEquals(7, strip.length * 2 - r.done());
        assertTrue(loaded.store(data, loaded.attach(page, loaded.name, LEVELS.edit(0, "Shop", 81, 5))));
        assertFalse(PLAN.current(data));
    }

    @Test
    public void verticalStripCapsAtTwentyFourAndKeepsLaneOrderAcrossZZero() {
        Survey page = Survey.capture(
            pos(20, 79, -5),
            pos(23, 82, 11),
            p -> p.y == 79 ? Cell.EARTH : p.y == 80 && p.x == 22 && p.z == 7 ? Cell.QUARTZ : Cell.AIR);
        CampusDeck strip = CampusDeck.fit(PLAN, page, 0, null, Finish.QUARTZ);
        assertEquals(Edge.EAST, strip.edge);
        assertEquals(4, strip.split());
        assertEquals(12, strip.length);
        AtomicInteger count = new AtomicInteger();
        Result r = strip.review(PLAN, page, SiteReservations.EMPTY, p -> {
            count.incrementAndGet();
            return sample(page, p);
        });
        assertEquals(224, count.get());
        assertEquals(1 << 23, r.installed);
        assertEquals(1, r.done());
        assertNull(new CampusDeck(0, Edge.EAST, 0, 13, Finish.QUARTZ).draft(PLAN, page));
        assertNull(new CampusDeck(0, Edge.WEST, 0, 12, Finish.QUARTZ).draft(PLAN, page));
        assertNull(strip.draft(INITIAL, page));
    }

    @Test
    public void tenPhasesPartitionTheFourArmsAndKeepFloorAndFinish() {
        CampusDeck free = new CampusDeck(2, Edge.SOUTH, 3, 4, Finish.BRICK);
        assertEquals(-1, free.phase());
        CampusDeck first = free.advance(), strip = first;
        java.util.Set<Integer> cells = new java.util.HashSet<>();
        for (int i = 0; i < CampusDeck.PHASES; i++) {
            assertTrue(strip.valid());
            assertEquals(i, strip.phase());
            assertEquals(free.level, strip.level);
            assertEquals(free.material, strip.material);
            for (int row = 0; row < strip.length; row++) for (int lane = 0; lane < 2; lane++) {
                int x = strip.x(row) + (strip.edge.vertical ? lane : 0);
                int z = strip.z(row) + (strip.edge.vertical ? 0 : lane);
                assertTrue(cells.add(x + z * 144));
            }
            strip = strip.advance();
        }
        assertEquals(208, cells.size());
        assertTrue(strip.same(first));
    }

    @Test
    public void everyArmIsInsideTheRingAndLeavesBothHatchesOpen() {
        for (Edge edge : Edge.values()) for (int i = 0; i <= edge.span() - 2; i++) {
            CampusDeck strip = new CampusDeck(0, edge, i, 2, Finish.BRICK);
            assertTrue(strip.valid());
            CampusLayout.Part arm = edge.band(0, 80);
            for (int row = 0; row < 2; row++) for (int lane = 0; lane < 2; lane++) {
                int x = strip.x(row) + (edge.vertical ? lane : 0);
                int z = strip.z(row) + (edge.vertical ? 0 : lane);
                assertTrue(arm.meets(x, z, 1, 1));
                assertFalse(z >= 85 && (x < 59 || x >= 85));
            }
        }
    }

    @Test
    public void refuseOnFirstUnsafeRowAndNeverReturnPartialCredit() {
        assertEquals(Issue.SUPPORT, review(page(79, Cell.AIR)).issue);
        assertEquals(Issue.FLOOR, review(page(80, Cell.BRICK)).issue);
        assertEquals(Issue.HEIGHT, review(page(82, Cell.GLASS)).issue);
        assertEquals(1, review(page(81, Cell.BLOCK)).row);
        for (Cell c : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.ACTIVE, Cell.CABLE }) {
            Survey page = Survey.capture(
                pos(-3, 79, 20),
                pos(2, 83, 23),
                p -> p.y == 79 ? Cell.EARTH
                    : p.x == 2 && p.z == 23 && p.y == 83 ? c : p.y == 80 ? Cell.PAVING : Cell.AIR);
            Result r = review(page);
            assertEquals(Issue.LOCK, r.issue);
            assertEquals(0, r.done());
        }
        Survey page = page(80, Cell.PAVING);
        CampusDeck strip = fit(page);
        SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(page, 4, 0, 2, 1, 1), false);
        assertEquals(Issue.LOCK, strip.review(PLAN, page, sites, p -> sample(page, p)).issue);
        CampusPlan low = INITIAL.attach(page, "Mill", LEVELS.edit(0, "Shop", 80, 2));
        assertEquals(Issue.LEVEL, strip.review(low, page, sites, p -> sample(page, p)).issue);
        assertEquals(
            Issue.MARGIN,
            new CampusDeck(0, Edge.SOUTH, 2, 4, Finish.COBBLE).review(PLAN, page, sites, p -> sample(page, p)).issue);
    }

    @Test
    public void changingAnAlreadyVisitedSupportOrPermissionInvalidatesTheQuote() {
        Survey page = page(80, Cell.PAVING);
        CampusSync.Check check = new CampusSync.Check(page);
        assertTrue(check.advance(p -> sample(page, p)));
        assertFalse(check.stale);
        for (Cell c : new Cell[] { Cell.AIR, Cell.UNKNOWN, Cell.PRIVATE, Cell.BRICK }) {
            Result r = fit(page).review(
                PLAN,
                page,
                SiteReservations.EMPTY,
                p -> p.x == 1 && p.y == 79 && p.z == 22 ? c.ordinal() : sample(page, p));
            assertEquals(Issue.RESCAN, r.issue);
            assertEquals(0, r.installed);
        }
    }

    private static PacketBuffer packet() {
        return new PacketBuffer(Unpooled.buffer());
    }

    @Test
    public void wireContainsOnlyBoundedDescriptorsAndStrictResultMasks() {
        CampusDeck deck = fit(page(80, Cell.PAVING));
        PacketBuffer buf = packet();
        new CampusDeckSync.Request(123, 2, deck, true).write(buf);
        assertEquals(17, buf.readableBytes());
        CampusDeckSync.Request r = CampusDeckSync.decode(2, buf);
        assertTrue(r.project);
        assertEquals(123, r.ticket);
        assertEquals(2, r.serial);
        assertTrue(deck.same(r.deck));
        assertFalse(deck.same(new CampusDeck(0, Edge.SOUTH, 3, 4, Finish.BRICK)));
        for (int i = 12; i < 17; i++) {
            buf.clear();
            r.write(buf);
            buf.setByte(i, 255);
            assertNull(CampusDeckSync.decode(1, buf));
        }
        buf.clear();
        r.write(buf);
        buf.writeByte(1);
        assertNull(CampusDeckSync.decode(1, buf));
        buf.writerIndex(16);
        assertNull(CampusDeckSync.decode(1, buf));
        buf.clear()
            .writeByte(0)
            .writeByte(-1)
            .writeInt(256);
        assertNull(CampusDeckSync.read(buf, deck));
        buf.clear()
            .writeByte(Issue.LOCK.ordinal())
            .writeByte(1)
            .writeInt(4);
        assertNull(CampusDeckSync.read(buf, deck));
        buf.clear()
            .writeByte(0)
            .writeByte(-1)
            .writeInt(255);
        assertEquals(
            8,
            CampusDeckSync.read(buf, deck)
                .done());
        buf.release();
    }
}
