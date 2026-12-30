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
