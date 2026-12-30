package com.gtie.forge;

import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusDeckSync.Request;
import com.gtie.forge.CampusFacade.Choice;
import com.gtie.forge.CampusFacade.Section;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusTerraceTest {

    // The main landing straddles the Z=0 seam. All targets have negative X.
    private static final CampusPlan START = CampusPlan.start(new Pos(0, -65, 199, 0));

    private static CampusFloors original() {
        return CampusFloors.EMPTY.edit(0, "Works", 199, 4)
            .edit(1, "Gallery", 203, 5)
            .style(5, CampusStyle.ATRIUM);
    }

    private static CampusFacade terrace(int side) {
        CampusFloors base = original();
        Bay old = CampusRooms.layout(base, 20);
        Bay bay = old.terrace(0, 1, side, true).bay;
        assertNotNull(bay);
        CampusFloors levels = base.patch(20, bay);
        assertNotNull(levels);
        Part room = bay.part(levels, 0, false);
        CampusBed bed = new CampusBed(room);
        int x = START.west + room.x, z = START.north + room.z;
        assertEquals(-4, z);
        Survey page = Survey.capture(
            new Pos(0, x + bed.west, 199, z - 1),
            new Pos(0, x + bed.east, side > 2 ? 203 : 202, z + room.depth),
            p -> p.y == 199 ? Cell.EARTH : Cell.AIR);
        assertTrue(CampusLayout.allowed(START, page, SiteReservations.EMPTY, levels));
        NBTTagCompound nbt = new NBTTagCompound();
        assertTrue(START.store(nbt, START.attach(page, "East", levels)));
        CampusPlan saved = CampusPlan.read((NBTTagCompound) nbt.copy(), null);
        assertArrayEquals(levels.encode(), saved.floors.encode());
        return CampusFacade.select(
            saved,
            page,
            new Choice(20, 0, (side - 1) % 2, bed.material, side > 2 ? Section.GARDEN_STAIR : Section.TERRACE));
    }

    private static CampusFacade bridge() {
        return bridge(false);
    }

    private static CampusFacade bridge(boolean through) {
        CampusFloors base = original();
        Bay rooms = CampusRooms.layout(base, 20);
        assertEquals("bridgeSpace", rooms.terrace(0, 1, 5, true).error);
        Bay linked = rooms.terrace(0, 1, through ? 8 : 6, true).bay;
        assertNotNull(linked);
        assertTrue(
            linked.room(1)
                .same(rooms.room(1)));
        CampusFloors next = base.patch(20, linked);
        assertNotNull(next);
        Part room = linked.part(next, 0, false);
        int x = START.west + room.x, z = START.north + room.z;
        Survey page = Survey.capture(
            new Pos(0, x - 1, 199, z - 2),
            new Pos(0, x + 19, 203, z + 8),
            p -> p.y == 199 ? Cell.EARTH : Cell.AIR);
        assertTrue(CampusLayout.allowed(START, page, SiteReservations.EMPTY, next));
        NBTTagCompound saved = new NBTTagCompound();
        assertTrue(START.store(saved, START.attach(page, "East", next)));
        CampusPlan restored = CampusPlan.read((NBTTagCompound) saved.copy(), null);
        assertArrayEquals(next.encode(), restored.floors.encode());
        Choice option = new Choice(
            20,
            0,
            1,
            CampusFacade.finish(linked, 0),
            through ? Section.GARDEN_LOOP : Section.GARDEN_BRIDGE);
        return CampusFacade.select(restored, page, option);
    }

    @Test
    public void throughBridgeRequiresBothTagsAnExplicitReleaseAndANewQuote() {
        CampusFacade wall = bridge(true), old = bridge();
        assertEquals(8, wall.room.roomData().terrace);
        assertEquals(6, old.room.roomData().terrace);
        assertNull(CampusFacade.select(old.plan, old.page, wall.choice));
        assertNull(CampusFacade.select(wall.plan, wall.page, old.choice));
        assertNull(
            CampusFacade.select(wall.plan, wall.page, new Choice(20, 0, 0, wall.choice.material, Section.GARDEN_LOOP)));
        assertNotNull(new CampusPaneBookmark(wall, 0).resolve(wall.plan, wall.page));
        assertFalse(CampusLayout.allowed(old.plan, old.page, SiteReservations.EMPTY, wall.plan.floors));
        assertFalse(CampusLayout.allowed(wall.plan, wall.page, SiteReservations.EMPTY, old.plan.floors));
        Bay released = old.room.bay.edit(0, Action.PIN).bay;
        CampusFloors loose = old.plan.floors.patch(20, released);
        assertTrue(CampusLayout.allowed(old.plan, old.page, SiteReservations.EMPTY, loose));
        assertTrue(
            CampusLayout
                .allowed(old.plan.attach(old.page, "East", loose), old.page, SiteReservations.EMPTY, wall.plan.floors));
        byte[] closed = old.plan.floors.encode(), open = wall.plan.floors.encode();
        assertEquals(closed.length, open.length);
        int changes = 0;
        for (int i = 0; i < open.length; i++) if (open[i] != closed[i]) {
            changes++;
            byte[] broken = open.clone();
            broken[i] = closed[i];
            assertNull(CampusFloors.decode(broken));
        }
        assertEquals(2, changes);
        Request quote = new Request(13, 0, null, null, old.choice, false);
        assertFalse(new Request(13, 1, null, null, wall.choice, true).matches(quote));
        SiteReservations lock = SiteReservations.EMPTY.with(PlatformDraft.local(wall.page, 18, 0, 4, 1, 1), false);
        assertEquals(Issue.LOCK, wall.review(lock, p -> { throw new AssertionError(); }).issue);
    }

    @Test
    public void bothStairsReachTheAvenueAndEveryStepHasHeadroomOnBothLanes() {
        CampusFacade wall = bridge(true);
        CampusTerrace t = wall.bed.terrace;
        Map<Pos, Cell> targets = new HashMap<>();
        Map<Pos, Integer> read = new HashMap<>();
        for (Point p : wall.points) assertNull(targets.put(p.pos, p.target));
        Bill bill = wall.review(SiteReservations.EMPTY, p -> {
            assertNull(read.put(p, 1));
            return wall.snapshot(p);
        });
        assertEquals(Issue.CLEAR, bill.issue);
        assertEquals(465, read.size());
        assertEquals(127, bill.missing.size());
        assertEquals(8, bill.steps);
        assertEquals(39, bill.glass);
        assertEquals(10, bill.lamps);
        assertEquals(60, t.count(wall.choice.material.cell));
        assertEquals(10, t.count(Cell.HEDGE));
        assertEquals(
            127,
            wall.inspect(
                p -> targets.containsKey(p) ? targets.get(p)
                    .ordinal() : wall.snapshot(p),
                false).done);
        for (int lane = 0; lane < 2; lane++) {
            TerraceWalk w = new TerraceWalk(t);
            w.lane = lane;
            assertEquals(lane == 0 ? 31 : 25, w.stops());
            double x0 = w.x(), z0 = w.z();
            for (int pass = 0; pass < 2; pass++) {
                w.descending = pass == 1;
                int stops = 0, up = 0, down = 0, street = 0;
                do {
                    stops++;
                    int x = wall.x + (int) Math.floor(w.x()), z = wall.z + (int) Math.floor(w.z());
                    int y = wall.room.y + (int) Math.ceil(w.rise());
                    if (w.street()) {
                        street++;
                        assertEquals(0, w.rise(), 0);
                        assertTrue(wall.bed.aisle(x - wall.x, z - wall.z));
                    }
                    if (w.rise() > 0) assertTrue(targets.containsKey(new Pos(0, x, y, z)));
                    for (int k = 1; k <= 2; k++) {
                        Pos head = new Pos(0, x, y + k, z);
                        assertTrue(read.containsKey(head));
                        assertFalse(targets.containsKey(head));
                        assertEquals(
                            Issue.HEIGHT,
                            wall.inspect(p -> p.equals(head) ? Cell.BLOCK.ordinal() : wall.snapshot(p), false).issue);
                    }
                    if (w.end()) break;
                    double x1 = w.x(), z1 = w.z(), y1 = w.rise();
                    int heading = w.heading();
                    assertTrue(w.move());
                    double distance = Math.abs(w.x() - x1) + Math.abs(w.z() - z1);
                    assertTrue(distance > 0 && distance <= 1);
                    assertEquals(
                        w.x() > x1 ? CampusWalk.EAST
                            : w.x() < x1 ? CampusWalk.WEST : w.z() > z1 ? CampusWalk.SOUTH : CampusWalk.NORTH,
                        heading);
                    assertTrue(Math.abs(w.rise() - y1) <= .5);
                    if (w.rise() > y1) up++;
                    if (w.rise() < y1) down++;
                } while (true);
                assertEquals(w.stops(), stops);
                assertEquals(4, up);
                assertEquals(4, down);
                assertEquals(lane == 0 ? 8 : 6, street);
                assertFalse(w.move());
                assertEquals(x0, w.x(), 0);
                assertEquals(z0, w.z(), 0);
            }
        }
    }

    @Test
    public void startAtFarStairAndCombinePartsWithSectorAndHeightWithoutHidingFailures() {
        CampusFacade wall = bridge(true);
        Bill all = wall.review(SiteReservations.EMPTY, wall::snapshot);
        TerraceWalk walk = new TerraceWalk(wall.bed.terrace);
        walk.otherEntry();
        assertTrue(walk.descending && !walk.nearRoom());
        for (int i = 0; i < 4; i++) assertTrue(walk.move());
        assertEquals(1.5, walk.rise(), 0);
        walk.switchLane();
        assertEquals(1.5, walk.rise(), 0);
        assertTrue(wall.bed.startUnderfoot(wall, all, walk));
        Point support = wall.review(SiteReservations.EMPTY, wall::snapshot).missing.get(0);
        assertTrue(walk.below(wall, support));
        assertEquals(200, support.pos.y);
        Bill partial = wall.inspect(p -> p.equals(support.pos) ? support.target.ordinal() : wall.snapshot(p), false);
        assertTrue(walk.below(wall, partial.missing.get(0)));
        assertEquals(Cell.STEPS_NORTH, partial.missing.get(0).target);
        walk.otherEntry();
        assertEquals(0, walk.at);
        CampusGardenScope filter = new CampusGardenScope(wall);
        int[] sizes = { 46, 22, 38, 20 };
        Map<Pos, Cell> seen = new HashMap<>();
        for (int n = 0; n < 4; n++) {
            filter.nextPart(partial);
            Bill shown = filter.visible(partial);
            assertEquals(sizes[n], shown.missing.size());
            assertEquals(n == 2 ? 1 : 0, shown.done);
            for (Point p : shown.missing) assertNull(seen.put(p.pos, p.target));
            if (n != 2) continue;
            filter.next(partial, true);
            filter.next(partial, false);
            Bill slice = filter.visible(partial);
            assertEquals(1, slice.done);
            for (Point p : slice.missing) assertEquals(200, p.pos.y);
            Pos hidden = new Pos(0, wall.x + 9, 203, wall.z);
            for (Cell c : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.ACTIVE, Cell.BLOCK }) {
                Bill stop = wall.inspect(p -> p.equals(hidden) ? c.ordinal() : wall.snapshot(p), false);
                assertNotEquals(Issue.CLEAR, stop.issue);
                assertSame(stop, filter.visible(stop));
                assertTrue(stop.missing.isEmpty());
            }
            for (int i = 0; i < 3; i++) filter.next(partial, false);
            filter.next(partial, true);
        }
        assertEquals(126, seen.size());
        filter.nextPart(partial);
        assertSame(partial, filter.visible(partial));
    }

    @Test
    public void bridgeRequiresBothTagsTheOutermostRailAndClearUpperBands() {
        CampusFacade wall = bridge();
        assertEquals(1155, wall.page.width * wall.page.depth * wall.page.height);
        assertNotNull(wall.frame);
        assertEquals(-6, wall.minZ());
        assertEquals(4, wall.maxZ());
        assertNull(
            CampusFacade
                .select(wall.plan, wall.page, new Choice(20, 0, 1, wall.choice.material, Section.GARDEN_STAIR)));
        assertNull(
            CampusFacade
                .select(wall.plan, wall.page, new Choice(20, 0, 0, wall.choice.material, Section.GARDEN_BRIDGE)));
        CampusFacade stair = terrace(4);
        assertFalse(CampusLayout.allowed(stair.plan, wall.page, SiteReservations.EMPTY, wall.plan.floors));
        assertFalse(CampusLayout.allowed(wall.plan, wall.page, SiteReservations.EMPTY, stair.plan.floors));
        CampusPaneBookmark mark = new CampusPaneBookmark(wall, 0);
        assertNotNull(mark.resolve(wall.plan, wall.page));
        assertNull(mark.resolve(wall.plan, stair.page));
        assertEquals(
            Issue.MARGIN,
            CampusFacade.select(wall.plan, stair.page, wall.choice)
                .review(SiteReservations.EMPTY, p -> { throw new AssertionError(); }).issue);
        byte[] a = wall.plan.floors.encode(), b = stair.plan.floors.encode();
        assertEquals(a.length, b.length);
        int diff = 0;
        for (int i = 0; i < a.length; i++) if (a[i] != b[i]) {
            diff++;
            byte[] corrupt = a.clone();
            corrupt[i] = b[i];
            assertNull(CampusFloors.decode(corrupt));
        }
        assertEquals(2, diff);
        Bay upstairs = new Bay(
            56,
            false,
            new CampusRooms.Room(14, 10, 6, 6, 0, 0),
            new CampusRooms.Room(1, 1, 6, 6, 0, 0));
        assertNotNull(stair.plan.floors.patch(56, upstairs));
        // patch validates the changed bay. The editor, server and decoder validate both storeys together.
        CampusFloors obstructed = wall.plan.floors.patch(56, upstairs);
        assertNotNull(obstructed);
        assertFalse(CampusLayout.allowed(wall.plan, wall.page, SiteReservations.EMPTY, obstructed));
        assertNull(CampusFloors.decode(obstructed.encode()));
        assertNull(
            original().patch(56, upstairs)
                .patch(20, wall.room.bay));
        SiteReservations reserve = SiteReservations.EMPTY.with(PlatformDraft.local(wall.page, 19, 0, 0, 1, 1), false);
        assertEquals(Issue.LOCK, wall.review(reserve, p -> { throw new AssertionError(); }).issue);
    }

    @Test
    public void twoContinuousLanesReachTheSecondLandingThenReturn() {
        CampusFacade wall = bridge();
        CampusTerrace t = wall.bed.terrace;
        assertEquals(122, wall.points.size());
        assertEquals(wall.points.size(), t.total());
        Map<Pos, Cell> targets = new HashMap<>();
        for (Point p : wall.points) assertNull(targets.put(p.pos, p.target));
        Map<Pos, Integer> cells = new HashMap<>();
        Bill empty = wall.review(SiteReservations.EMPTY, p -> {
            assertNull(cells.put(p, 1));
            return wall.snapshot(p);
        });
        assertEquals(Issue.CLEAR, empty.issue);
        assertEquals(433, cells.size());
        assertEquals(122, empty.missing.size());
        assertEquals(4, empty.steps);
        assertEquals(t.count(Cell.GLOW), empty.lamps);
        assertEquals(t.count(Cell.GLASS), empty.glass);
        Bill complete = wall.inspect(
            p -> targets.containsKey(p) ? targets.get(p)
                .ordinal() : wall.snapshot(p),
            false);
        assertEquals(122, complete.done);
        for (int lane = 0; lane < 2; lane++) {
            TerraceWalk walk = new TerraceWalk(t);
            walk.lane = lane;
            assertEquals(lane == 0 ? 16 : 14, walk.stops());
            for (int pass = 0; pass < 2; pass++) {
                int count = 0;
                do {
                    count++;
                    if (walk.at >= 6) {
                        int x = wall.x + (int) Math.floor(walk.x()), z = wall.z + (int) Math.floor(walk.z());
                        assertEquals(2, walk.rise(), 0);
                        Pos floor = new Pos(0, x, 201, z);
                        assertTrue(targets.containsKey(floor));
                        for (int y = 202; y <= 203; y++) {
                            Pos head = new Pos(0, x, y, z);
                            assertTrue(cells.containsKey(head));
                            assertFalse(targets.containsKey(head));
                            assertEquals(
                                Issue.HEIGHT,
                                wall.inspect(
                                    p -> p.equals(head) ? Cell.BLOCK.ordinal() : wall.snapshot(p),
                                    false).issue);
                        }
                        if (x >= wall.x + 12 && x < wall.x + 16) {
                            assertEquals(Cell.GLASS, targets.get(floor));
                            assertEquals(1, walk.missing(wall, empty));
                        }
                    }
                    if (walk.end()) break;
                    double x = walk.x(), z = walk.z();
                    assertTrue(walk.move());
                    double distance = Math.abs(x - walk.x()) + Math.abs(z - walk.z());
                    assertTrue(distance > 0 && distance <= 1);
                } while (true);
                assertEquals(walk.stops(), count);
                assertFalse(walk.move());
                if (pass == 0) {
                    assertEquals(CampusWalk.EAST, walk.heading());
                    assertEquals(wall.x + 17.5, wall.x + walk.x(), 0);
                    walk.descending = true;
                    assertEquals(CampusWalk.WEST, walk.heading());
                }
            }
        }
    }

    @Test
    public void bridgeFiltersHaveDisjointCreditsAndStopOnHiddenObstruction() {
        CampusFacade wall = bridge();
        CampusGardenScope focus = new CampusGardenScope(wall);
        Bill all = wall.review(SiteReservations.EMPTY, wall::snapshot);
        assertSame(all, focus.visible(all));
        Map<Pos, Cell> unique = new HashMap<>();
        for (int k = 0; k < 3; k++) {
            focus.next(all, true);
            assertTrue(focus.sector() >= 0);
            for (int row = 200; row <= 202; row++) {
                focus.next(all, false);
                assertEquals(row, focus.height());
                for (Point p : focus.visible(all).missing) {
                    assertEquals(row, p.pos.y);
                    assertEquals(focus.sector(), wall.plan.sector(p.pos.x, p.pos.z));
                    assertNull(unique.put(p.pos, p.target));
                }
            }
            focus.next(all, false);
            assertEquals(-1, focus.height());
        }
        assertEquals(122, unique.size());
        focus.next(all, true);
        assertSame(all, focus.visible(all));
        TerraceWalk walk = new TerraceWalk(wall.bed.terrace);
        while (!walk.end()) assertTrue(walk.move());
        walk.switchLane();
        assertTrue(walk.end());
        assertEquals(1, walk.lane);
        assertTrue(wall.bed.startUnderfoot(wall, all, walk));
        Bill picked = wall.review(SiteReservations.EMPTY, wall::snapshot);
        Point base = picked.missing.get(0);
        assertTrue(walk.below(wall, base));
        assertEquals(200, base.pos.y);
        Bill partial = wall.inspect(p -> p.equals(base.pos) ? base.target.ordinal() : wall.snapshot(p), false);
        assertEquals(201, partial.missing.get(0).pos.y);
        assertTrue(walk.below(wall, partial.missing.get(0)));
        focus.next(partial, true);
        focus.next(partial, true);
        assertEquals(1, focus.visible(partial).done);
        assertEquals(43, focus.visible(partial).missing.size());
        Pos opposite = new Pos(0, wall.x + 9, 203, wall.z);
        for (Cell obstacle : new Cell[] { Cell.BLOCK, Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE }) {
            Bill stopped = wall.inspect(p -> p.equals(opposite) ? obstacle.ordinal() : wall.snapshot(p), false);
            assertSame(stopped, focus.visible(stopped));
            assertNotEquals(Issue.CLEAR, stopped.issue);
            assertTrue(stopped.missing.isEmpty());
            assertEquals(0, stopped.done);
        }
    }

    @Test
    public void checkEveryHalfTreadInBothDirectionsOnBothLanes() {
        for (int side : new int[] { 3, 4 }) {
            CampusFacade wall = terrace(side);
            CampusTerrace t = wall.bed.terrace;
            assertEquals(9, CampusTerrace.footprint(wall.room).depth);
            assertEquals(58, t.total());
            assertEquals(t.total(), wall.points.size());
            assertEquals(30, t.count(wall.choice.material.cell));
            assertEquals(14, t.count(Cell.GLASS));
            assertEquals(6, t.count(Cell.HEDGE));
            assertEquals(4, t.count(Cell.GLOW));
            assertEquals(4, t.count(t.stair()));
            assertEquals(side == 3 ? Cell.STEPS_SOUTH : Cell.STEPS_NORTH, t.stair());
            Map<Pos, Integer> built = new HashMap<>();
            for (Point point : wall.points) {
                assertNull(built.put(point.pos, point.target.ordinal()));
                assertTrue(point.pos.x < 0);
                assertFalse(wall.bed.aisle(point.pos.x - wall.x, point.pos.z - wall.z));
            }
            Bill empty = wall.review(SiteReservations.EMPTY, wall::snapshot);
            assertEquals(4, empty.steps);
            Bill complete = wall.inspect(p -> built.getOrDefault(p, wall.snapshot(p)), false);
            assertEquals(Issue.CLEAR, complete.issue);
            assertEquals(58, complete.done);
            for (int lane = 0; lane < 2; lane++) {
                TerraceWalk walk = new TerraceWalk(t);
                walk.lane = lane;
                for (int direction = 0; direction < 2; direction++) {
                    walk.descending = direction == 1;
                    assertEquals((side == 3) != walk.descending ? CampusWalk.SOUTH : CampusWalk.NORTH, walk.heading());
                    int visits = 0;
                    do {
                        visits++;
                        int i = (int) Math.floor(walk.x()), j = (int) Math.floor(walk.z());
                        double rise = walk.rise();
                        assertEquals(0, walk.missing(wall, complete));
                        assertEquals((int) Math.ceil(rise), walk.missing(wall, empty));
                        for (int h = 1; h <= 2; h++) assertEquals(Cell.AIR, t.target(i, j, (int) Math.ceil(rise) + h));
                        if (walk.at >= 2 && walk.at <= 5) {
                            int course = (walk.at - 2) / 2 + 1;
                            assertEquals(t.stair(), t.target(i, j, course));
                            assertEquals(course - (walk.at % 2 == 0 ? .5 : 0), rise, 0);
                            assertEquals(Cell.GLASS, t.target(t.left, j, course + 1));
                            assertEquals(Cell.GLASS, t.target(t.left + 3, j, course + 1));
                        }
                        if (walk.at == 6) {
                            assertEquals(2, rise, 0);
                            assertEquals(wall.choice.material.cell, t.target(i, j, 2));
                            assertEquals(Cell.HEDGE, t.target(t.left, j, 3));
                            assertEquals(Cell.GLASS, t.target(i, t.row(false, 3), 3));
                        }
                    } while (walk.move());
                    assertEquals(7, visits);
                    assertTrue(walk.end());
                }
            }
        }
    }

    @Test
    public void startingFromTheWalkPrioritisesOnlyTheChosenColumn() {
        for (int side : new int[] { 3, 4 }) {
            CampusFacade wall = terrace(side);
            CampusBed bed = wall.bed;
            Bill quote = wall.review(SiteReservations.EMPTY, wall::snapshot);
            TerraceWalk walk = new TerraceWalk(bed.terrace);
            assertFalse(bed.startUnderfoot(wall, quote, walk));
            for (int n = 0; n < 4; n++) assertTrue(walk.move());
            walk.lane = 1;
            assertFalse(bed.startUnderfoot(wall, null, walk));
            assertTrue(bed.startUnderfoot(wall, quote, walk));
            Point support = bed.selected(wall, quote, false);
            assertEquals(wall.choice.material.cell, support.target);
            assertTrue(walk.below(wall, support));
            assertSame(support, wall.inspect(wall::snapshot, false).missing.get(0));
            Bill partial = wall
                .inspect(p -> p.equals(support.pos) ? support.target.ordinal() : wall.snapshot(p), false);
            Point tread = partial.missing.get(0);
            assertEquals(bed.terrace.stair(), tread.target);
            assertTrue(walk.below(wall, tread));
            assertEquals(support.pos.y + 1, tread.pos.y);
            assertEquals(1, walk.missing(wall, partial));
            Bill next = wall.inspect(
                p -> p.equals(support.pos) ? support.target.ordinal()
                    : p.equals(tread.pos) ? tread.target.ordinal() : wall.snapshot(p),
                false);
            assertFalse(bed.startUnderfoot(wall, next, walk));
            assertEquals(2, next.done);
            assertEquals(56, next.missing.size());
            assertEquals(200, next.missing.get(0).pos.y);
            assertEquals(0, walk.missing(wall, next));
        }
    }

    @Test
    public void upperGalleryAndOldTerraceRecordsRemainIndependent() {
        CampusFacade old = terrace(1), stairs = terrace(3);
        byte[] flat = old.plan.floors.encode(), up = stairs.plan.floors.encode();
        assertEquals(flat.length, up.length);
        int changes = 0;
        for (int i = 0; i < up.length; i++) if (up[i] != flat[i]) {
            changes++;
            assertEquals(flat[i] + 40, up[i]);
            byte[] bad = up.clone();
            bad[i] = 60;
            assertNull(CampusFloors.decode(bad));
        }
        assertEquals(1, changes);
        assertArrayEquals(
            flat,
            CampusFloors.decode(flat)
                .encode());
        assertFalse(CampusLayout.allowed(old.plan, stairs.page, SiteReservations.EMPTY, stairs.plan.floors));
        assertNull(CampusFacade.select(old.plan, stairs.page, stairs.choice));
        assertNull(CampusFacade.select(stairs.plan, stairs.page, old.choice));
        assertFalse(
            new Request(9, 2, null, null, stairs.choice, true)
                .matches(new Request(9, 1, null, null, old.choice, false)));
        CampusPaneBookmark bookmark = new CampusPaneBookmark(stairs, 0);
        assertFalse(bookmark.fits(old.page));
        assertNull(bookmark.resolve(stairs.plan, old.page));
        assertNotNull(bookmark.resolve(stairs.plan, stairs.page));
        assertEquals(
            Issue.MARGIN,
            CampusFacade.select(stairs.plan, old.page, stairs.choice)
                .review(SiteReservations.EMPTY, p -> { throw new AssertionError(); }).issue);
        Bay upper = new Bay(56, false, new CampusRooms.Room(9, 14, 6, 6, 0, 0), new CampusRooms.Room(1, 1, 6, 6, 0, 0));
        CampusFloors covered = original().patch(56, upper);
        assertNotNull(covered);
        assertNull(covered.patch(20, stairs.room.bay));
        assertNotNull(covered.patch(20, old.room.bay));
        assertFalse(
            CampusLayout
                .allowed(stairs.plan, stairs.page, SiteReservations.EMPTY, stairs.plan.floors.patch(56, upper)));
    }

    @Test
    public void stairRecheckIncludesCeilingOrientationSupportsAndTheLastRow() {
        for (int side : new int[] { 3, 4 }) {
            CampusFacade wall = terrace(side);
            CampusTerrace t = wall.bed.terrace;
            Map<Pos, Integer> checked = new HashMap<>();
            Bill quote = wall.review(SiteReservations.EMPTY, p -> {
                assertNull(checked.put(p, 1));
                return wall.snapshot(p);
            });
            assertEquals(Issue.CLEAR, quote.issue);
            assertEquals(289, checked.size());
            assertEquals(58, quote.missing.size());
            for (int i = 1; i <= 2; i++) for (int step = 0; step <= 2; step++) {
                int x = wall.x + t.left + i, z = wall.z + t.row(false, step);
                Pos low = new Pos(0, x, 199, z), high = new Pos(0, x, step == 0 ? 202 : 203, z);
                assertTrue(checked.containsKey(high));
                assertEquals(
                    Issue.SUPPORT,
                    wall.inspect(p -> p.equals(low) ? Cell.AIR.ordinal() : wall.snapshot(p), false).issue);
                assertEquals(
                    Issue.RESCAN,
                    wall.review(
                        SiteReservations.EMPTY,
                        p -> p.equals(high) ? Cell.BLOCK.ordinal() : wall.snapshot(p)).issue);
                for (Cell cell : new Cell[] { Cell.BLOCK, Cell.UNKNOWN, Cell.PRIVATE, Cell.ACTIVE }) {
                    Bill stop = wall.inspect(p -> p.equals(high) ? cell.ordinal() : wall.snapshot(p), false);
                    assertEquals(cell == Cell.BLOCK ? Issue.HEIGHT : Issue.LOCK, stop.issue);
                    assertEquals(high, stop.problem);
                    assertTrue(stop.missing.isEmpty());
                    assertEquals(0, stop.done);
                }
                if (step == 2) continue;
                Pos stair = new Pos(0, x, 200 + step, z);
                Cell reversed = side == 3 ? Cell.STEPS_NORTH : Cell.STEPS_SOUTH;
                assertEquals(
                    Issue.STEP,
                    wall.inspect(p -> p.equals(stair) ? reversed.ordinal() : wall.snapshot(p), false).issue);
                Bill partial = wall.inspect(
                    p -> p.equals(stair) ? t.stair()
                        .ordinal() : wall.snapshot(p),
                    false);
                assertEquals(1, partial.done);
                assertEquals(3, partial.steps);
            }
            int x = wall.x + t.left, z = wall.z + t.row(false, 3);
            Pos o = wall.page.origin;
            SiteReservations reserved = SiteReservations.EMPTY
                .with(PlatformDraft.local(wall.page, x - o.x, 0, z - o.z, 1, 1), false);
            assertEquals(Issue.LOCK, wall.review(reserved, p -> { throw new AssertionError(); }).issue);
        }
    }

    @Test
    public void hybridSetsBackOnlyAnUnfittedRoomAndKeepsTheDoorOpen() {
        CampusFloors base = CampusFloors.EMPTY.edit(0, "Works", 199, 6);
        for (int id = 20; id <= 23; id++) {
            Bay old = CampusRooms.layout(base, id);
            Bay next = old.terrace(0, 2, 1, true).bay;
            if (id == 23) {
                // Width eight is already minimal, and the next shed starts two blocks behind it.
                assertNull(next);
                assertEquals("terraceSpace", old.terrace(0, 2, 1, true).error);
                assertTrue(old.same(CampusRooms.generated(base, id)));
                continue;
            }
            assertNotNull(next);
            assertNotNull(base.patch(id, next));
            assertEquals(
                4,
                next.room(0)
                    .landing(next.q).w);
            assertTrue(
                next.room(0)
                    .landing(next.q)
                    .fits());
            assertTrue(next.room(0).w >= 8);
            assertTrue(CampusBed.central(next.entrance(0)));
            assertEquals(2, next.room(0).bed);
            for (int i = 1; i < old.size(); i++) assertTrue(
                old.room(i)
                    .same(next.room(i)));
            if (next.room(0).w < old.room(0).w) {
                Bay existing = old.bed(0, 2, true).bay.edit(0, Action.PIN).bay;
                assertEquals("terraceSpace", existing.terrace(0, 2, 1, true).error);
            }
        }
    }

    @Test
    public void legacyBedsStayDryPinsNeedASavedReleaseAndSiblingsKeepTheirShape() {
        CampusFacade wall = terrace(1);
        Bay next = wall.room.bay;
        CampusFloors base = original();
        Bay old = CampusRooms.layout(base, 20);
        Bay justBed = old.bed(0, 1, true).bay;
        CampusFloors prior = base.patch(20, justBed);
        assertArrayEquals(
            prior.encode(),
            CampusFloors.decode(prior.encode())
                .encode());
        assertEquals(
            0,
            CampusFloors.decode(prior.encode()).rooms.find(20)
                .room(0).terrace);
        assertEquals(prior.encode().length, wall.plan.floors.encode().length);
        assertTrue(
            old.room(1)
                .same(next.room(1)));
        assertEquals("pinned", next.terrace(0, 1, 2, true).error);
        Bay loose = next.edit(0, Action.PIN).bay;
        CampusFloors released = base.patch(20, loose);
        assertTrue(CampusLayout.allowed(wall.plan, wall.page, SiteReservations.EMPTY, released));
        CampusPlan second = wall.plan.attach(wall.page, "East", released);
        for (int side : new int[] { 0, 2 }) {
            CampusFloors change = base.patch(20, loose.terrace(0, 1, side, true).bay);
            assertFalse(CampusLayout.allowed(wall.plan, wall.page, SiteReservations.EMPTY, change));
            assertTrue(CampusLayout.allowed(second, wall.page, SiteReservations.EMPTY, change));
            if (side == 0) assertArrayEquals(prior.encode(), change.encode());
        }
        byte[] bytes = wall.plan.floors.encode();
        for (int i = 0; i < bytes.length; i++) if (bytes[i] != prior.encode()[i]) {
            assertEquals(32, bytes[i] ^ prior.encode()[i]);
            bytes[i] |= 96;
            assertNull(CampusFloors.decode(bytes));
        }
    }

    @Test
    public void onlyASavedSideCanResumeTheDryGuide() {
        CampusFacade wall = terrace(1);
        Choice wrong = new Choice(20, 0, 1, wall.choice.material, Section.TERRACE);
        assertNull(CampusFacade.select(wall.plan, wall.page, wrong));
        Request request = new Request(12, 1, null, null, wall.choice, false);
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            request.write(buffer);
            assertEquals(16, buffer.readableBytes());
            assertTrue(
                CampusDeckSync.decode(8, buffer)
                    .matches(request));
            buffer.readerIndex(0);
            buffer.setByte(14, Section.TERRACE.code << 4 | 2);
            assertNull(CampusDeckSync.decode(8, buffer));
        } finally {
            buffer.release();
        }
        CampusPaneBookmark mark = new CampusPaneBookmark(wall, 100);
        assertNotNull(mark.resolve(wall.plan, wall.page));
        assertNull(mark.resolve(wall.plan.attach(wall.page, "East"), wall.page));
        Survey shortPage = Survey.capture(wall.page.origin, wall.page.origin, p -> Cell.EARTH);
        assertNull(mark.resolve(wall.plan, shortPage));
        assertEquals(
            Issue.MARGIN,
            CampusFacade.select(wall.plan, shortPage, wall.choice)
                .review(SiteReservations.EMPTY, p -> { throw new AssertionError(); }).issue);
    }

    @Test
    public void countTwoSectorsOnceAndFinishTheChosenSideBeforeCrossingZero() {
        for (int side : new int[] { 1, 2 }) {
            CampusFacade wall = terrace(side);
            CampusFacade bed = CampusFacade
                .select(wall.plan, wall.page, new Choice(20, 0, 0, wall.choice.material, Section.BED));
            assertEquals(8, bed.points.size());
            Map<Pos, Integer> built = new HashMap<>();
            for (Point p : bed.points) built.put(p.pos, p.target.ordinal());
            Map<Pos, Integer> samples = new HashMap<>();
            Bill quote = wall.review(SiteReservations.EMPTY, p -> {
                assertNull(samples.put(p, 1));
                return wall.snapshot(p);
            });
            assertEquals(Issue.CLEAR, quote.issue);
            assertEquals(269, samples.size());
            assertEquals(36, quote.missing.size());
            assertEquals(CampusTerrace.COUNT, quote.missing.size());
            assertEquals(10, quote.glass);
            assertEquals(2, quote.lamps);
            assertEquals(4, wall.bed.terrace.count(Cell.HEDGE));
            assertEquals(20, wall.bed.terrace.count(wall.choice.material.cell));
            Point first = wall.bed.selected(wall, quote, false);
            Point other = wall.bed.nextSector(wall, quote, true);
            assertNotNull(other);
            assertNotEquals(first.pos.z < 0, other.pos.z < 0);
            assertSame(other, wall.bed.selected(wall, quote, false));
            boolean partial = side == 1;
            if (partial) built.put(first.pos, first.target.ordinal());
            boolean crossed = false;
            for (int n = partial ? 1 : 0; n <= 36; n++) {
                Bill live = wall.inspect(p -> built.getOrDefault(p, wall.snapshot(p)), false);
                assertEquals(Issue.CLEAR, live.issue);
                assertEquals(n, live.done);
                assertEquals(36 - n, live.missing.size());
                if (n == 36) break;
                Point p = live.missing.get(0);
                assertTrue(p.pos.x < 0);
                assertFalse(wall.bed.aisle(p.pos.x - wall.x, p.pos.z - wall.z));
                if (!crossed && (p.pos.z < 0) != (other.pos.z < 0)) {
                    assertSame(wall.points.get(partial ? 1 : 0), p);
                    crossed = true;
                }
                if (crossed) assertNotEquals(p.pos.z < 0, other.pos.z < 0);
                assertNull(built.put(p.pos, p.target.ordinal()));
            }
            assertTrue(crossed);
            for (int lane = 0; lane < 2; lane++) {
                Pos block = new Pos(0, wall.maxX(), 201, wall.z + 4 - lane);
                assertEquals(
                    Issue.RESCAN,
                    wall.review(
                        SiteReservations.EMPTY,
                        p -> p.equals(block) ? Cell.BLOCK.ordinal() : wall.snapshot(p)).issue);
                Bill stop = wall.inspect(
                    p -> p.equals(block) ? Cell.BLOCK.ordinal() : built.getOrDefault(p, wall.snapshot(p)),
                    false);
                assertEquals(Issue.HEIGHT, stop.issue);
                assertEquals(0, stop.done);
                assertTrue(stop.missing.isEmpty());
            }
            for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE, Cell.NETWORK }) {
                assertEquals(
                    Issue.LOCK,
                    wall.inspect(p -> p.equals(first.pos) ? cell.ordinal() : wall.snapshot(p), false).issue);
            }
            Pos o = wall.page.origin;
            SiteReservations sites = SiteReservations.EMPTY
                .with(PlatformDraft.local(wall.page, first.pos.x - o.x, 0, first.pos.z - o.z, 1, 1), false);
            assertFalse(CampusLayout.allowed(START, wall.page, sites, wall.plan.floors));
            assertEquals(Issue.LOCK, wall.review(sites, p -> { throw new AssertionError(); }).issue);
        }
    }
}
