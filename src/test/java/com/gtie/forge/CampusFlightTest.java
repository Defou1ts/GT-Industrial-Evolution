package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Choice;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusFlightTest {

    private static final CampusPlan INITIAL = CampusPlan.start(new Pos(0, -1, 80, -1));

    private static Pos pos(boolean east, int x, int y, int z) {
        return new Pos(0, INITIAL.west + (east ? 143 - x : x), y, INITIAL.north + z);
    }

    private static boolean anchor(int x, int z) {
        return (x >= 59 && x <= 60 && z >= 85 && z <= 86) || (x >= 57 && x <= 58 && z == 83);
    }

    private static CampusFlight flight(boolean east, int rise, Finish finish, Map<Pos, Cell> changes) {
        Survey page = Survey.capture(pos(east, 50, 79, 82), pos(east, 61, 82 + rise, 94), p -> {
            if (changes.containsKey(p)) return changes.get(p);
            int x = p.x - INITIAL.west;
            if (anchor(east ? 143 - x : x, p.z - INITIAL.north)) {
                if (p.y == 80 || p.y == 80 + rise) return finish.cell;
                if (p.y == 79 + rise) return Cell.EARTH;
            }
            return p.y == 79 ? Cell.EARTH : Cell.AIR;
        });
        CampusFloors floors = CampusFloors.EMPTY.edit(0, "Shop", 80, 3)
            .edit(1, "High", 96, 4)
            .edit(2, "Gallery", 80 + rise, 3);
        CampusPlan saved = INITIAL.attach(page, "Plant", floors);
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(INITIAL.store(data, saved));
        return new CampusFlight(CampusPlan.read(data, null), page, new Choice(east, finish));
    }

    private static Bill review(CampusFlight f) {
        AtomicInteger reads = new AtomicInteger();
        Bill b = f.review(SiteReservations.EMPTY, p -> {
            reads.incrementAndGet();
            return f.snapshot(p);
        });
        if (b.issue == Issue.CLEAR) assertEquals(f.samples(), reads.get());
        assertTrue(reads.get() <= 512);
        return b;
    }

    @Test
    public void everyManualPlacementHasAnExistingNeighbourEvenOnTheReturnLanding() {
        int[][] faces = { { 0, -1, 0 }, { 1, 0, 0 }, { -1, 0, 0 }, { 0, 0, 1 }, { 0, 0, -1 } };
        for (boolean east : new boolean[] { false, true }) for (int rise = 4; rise <= 8; rise++) {
            Map<Pos, Cell> placed = new HashMap<>();
            CampusFlight f = flight(east, rise, Finish.COBBLE, placed);
            Bill b = review(f);
            assertEquals(Issue.CLEAR, b.issue);
            for (Point point : b.missing) {
                Pos p = point.pos;
                boolean supported = false;
                for (int[] face : faces) {
                    Pos q = new Pos(0, p.x + face[0], p.y + face[1], p.z + face[2]);
                    if (placed.containsKey(q) || CampusDeck.support(Survey.type(f.snapshot(q)))) supported = true;
                    // Upright stairs can always be placed on top of a full block.
                    if (point.stair()) break;
                }
                assertTrue(p.x + "/" + p.y + "/" + p.z, supported);
                placed.put(p, point.target);
            }
        }
    }

    @Test
    public void allRisesUseDisjointDeckHatchAndStairCellsAndSurviveAResurvey() {
        for (boolean east : new boolean[] { false, true }) for (int rise = 4; rise <= 8; rise++) {
            Map<Pos, Cell> changes = new HashMap<>();
            CampusFlight f = flight(east, rise, Finish.BRICK, changes);
            Bill b = review(f);
            assertEquals(Issue.CLEAR, b.issue);
            assertEquals(2 * rise, b.steps);
            assertEquals(28, b.glass);
            assertEquals(64 + 4 * ((rise + 1) / 2), b.solids());
            assertEquals(f.points.size(), b.missing.size());
            assertEquals(80 + rise, f.top.y);
            for (Point p : b.missing) {
                int x = p.pos.x - INITIAL.west, z = p.pos.z - INITIAL.north;
                if (east) x = 143 - x;
                assertFalse(anchor(x, z));
                assertFalse(x >= 57 && x <= 58 && z >= 85 && z <= 86);
                assertFalse(x < 51 || x > 60 || z < 83 || z > 93);
                assertNull(changes.put(p.pos, p.target));
            }
            assertEquals(Cell.STEPS_SOUTH, changes.get(pos(east, 55, 81, 87)));
            assertEquals(Cell.STEPS_NORTH, changes.get(pos(east, 51, 81 + (rise + 1) / 2, 90)));
            CampusFlight built = flight(east, rise, Finish.BRICK, changes);
            Bill complete = review(built);
            assertEquals(Issue.CLEAR, complete.issue);
            assertEquals(f.points.size(), complete.done);
            assertTrue(complete.missing.isEmpty());
            assertEquals(0, complete.solids() + complete.steps + complete.glass);
        }
    }

    @Test
    public void alreadyBuiltBlocksAdvanceByOneAndWrongStairsNeverEarnCredit() {
        Map<Pos, Cell> changes = new HashMap<>();
        CampusFlight f = flight(false, 4, Finish.COBBLE, changes);
        Point next = null;
        for (Point p : f.points) {
            if (p.stair()) {
                next = p;
                break;
            }
            changes.put(p.pos, p.target);
        }
        assertNotNull(next);
        CampusFlight partial = flight(false, 4, Finish.COBBLE, changes);
        Bill b = review(partial);
        assertEquals(changes.size(), b.done);
        assertEquals(next.pos, b.missing.get(0).pos);
        changes.put(next.pos, next.target);
        Bill advanced = partial.inspect(
            p -> changes.containsKey(p) ? changes.get(p)
                .ordinal() : partial.snapshot(p),
            false);
        assertEquals(b.done + 1, advanced.done);
        assertEquals(b.steps - 1, advanced.steps);
        assertEquals(pos(false, 56, 81, 87), advanced.missing.get(0).pos);
        for (Cell c : new Cell[] { Cell.STEPS_NORTH, Cell.STEPS_WEST, Cell.BLOCK }) {
            changes.put(next.pos, c);
            Bill wrong = review(flight(false, 4, Finish.COBBLE, changes));
            assertEquals(Issue.STEP, wrong.issue);
            assertEquals(next.pos, wrong.problem);
            assertEquals(0, wrong.done);
            assertTrue(wrong.missing.isEmpty());
        }
    }

    @Test
    public void reversedClearanceAndHatchChangesRefuseTheWholePackage() {
        Map<Pos, Cell> changes = new HashMap<>();
        CampusFlight f = flight(true, 4, Finish.QUARTZ, changes);
        assertEquals(Issue.LEVEL, review(flight(true, 3, Finish.QUARTZ, changes)).issue);
        assertEquals(Issue.LEVEL, review(flight(true, 9, Finish.QUARTZ, changes)).issue);
        SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(f.page, 0, 0, 0, 1, 1), false);
        assertEquals(Issue.LOCK, f.review(sites, f::snapshot).issue);
        for (Cell c : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE, Cell.CABLE, Cell.UNSUPPORTED }) {
            changes.put(pos(true, 50, 86, 94), c);
            assertEquals(Issue.LOCK, review(flight(true, 4, Finish.QUARTZ, changes)).issue);
            Pos last = f.points.get(f.points.size() - 1).pos;
            assertEquals(
                Issue.RESCAN,
                f.review(SiteReservations.EMPTY, p -> last.equals(p) ? c.ordinal() : f.snapshot(p)).issue);
        }
        verify(pos(true, 57, 82, 86), Cell.GLASS, Issue.HATCH);
        verify(pos(true, 58, 84, 83), Cell.AIR, Issue.ANCHOR);
        verify(pos(true, 59, 80, 85), Cell.PAVING, Issue.ANCHOR);
        verify(pos(true, 59, 83, 85), Cell.AIR, Issue.SUPPORT);
        verify(pos(true, 51, 79, 92), Cell.AIR, Issue.SUPPORT);
        verify(pos(true, 51, 86, 86), Cell.GLASS, Issue.HEIGHT);
        verify(pos(true, 55, 83, 87), Cell.GLASS, Issue.HEIGHT);
    }

    private static void verify(Pos target, Cell value, Issue issue) {
        Map<Pos, Cell> changes = new HashMap<>();
        CampusFlight f = flight(true, 4, Finish.QUARTZ, changes);
        changes.put(target, value);
        Bill b = review(flight(true, 4, Finish.QUARTZ, changes));
        assertEquals(issue, b.issue);
        assertEquals(target, b.problem);
        assertEquals(issue, f.inspect(p -> p.equals(target) ? value.ordinal() : f.snapshot(p), false).issue);
        assertEquals(
            Issue.RESCAN,
            f.review(SiteReservations.EMPTY, p -> p.equals(target) ? value.ordinal() : f.snapshot(p)).issue);
    }

    @Test
    public void onlyATicketedReviewOfThisSideAndFinishCanMatch() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        CampusDeckSync.Request r = new CampusDeckSync.Request(45, 2, null, new Choice(true, Finish.BRICK), false);
        r.write(buf);
        assertEquals(14, buf.readableBytes());
        CampusDeckSync.Request guide = CampusDeckSync.decode(5, buf);
        assertTrue(guide.project);
        assertTrue(guide.matches(r));
        assertFalse(guide.matches(new CampusDeckSync.Request(46, 2, null, r.flight, false)));
        assertFalse(guide.matches(new CampusDeckSync.Request(45, 2, null, new Choice(false, Finish.BRICK), false)));
        assertFalse(guide.matches(new CampusDeckSync.Request(45, 2, null, new Choice(true, Finish.QUARTZ), false)));
        assertFalse(
            guide.matches(
                new CampusDeckSync.Request(
                    45,
                    2,
                    new CampusDeck(0, CampusDeck.Edge.SOUTH, 0, 4, Finish.BRICK),
                    false)));
        for (int i = 12; i <= 13; i++) {
            buf.clear();
            r.write(buf);
            buf.setByte(i, 255);
            assertNull(CampusDeckSync.decode(4, buf));
        }
        buf.clear();
        r.write(buf);
        assertNull(CampusDeckSync.decode(1, buf));
        buf.writeByte(1);
        assertNull(CampusDeckSync.decode(5, buf));
        buf.writerIndex(13);
        assertNull(CampusDeckSync.decode(4, buf));
        buf.release();
    }
}
