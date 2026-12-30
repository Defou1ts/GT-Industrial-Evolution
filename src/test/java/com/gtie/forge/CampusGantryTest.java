package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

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
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.GantryBranch.Slot;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusGantryTest {

    private final CampusPlan start = CampusPlan.start(new Pos(0, -1, 80, -1));
    private final CampusFloors levels = CampusFloors.EMPTY.edit(0, "Shop", 80, 4)
        .edit(1, "Gallery", 84, 4);

    private CampusFacade build(boolean west, int setting, CampusStyle style) {
        CampusFloors base = levels.style(3, style);
        Pos p = new Pos(0, start.west + 1, 84, start.north + 1);
        Survey blank = Survey.capture(p, p, pos -> Cell.AIR);
        CampusWalk walk = new CampusWalk(new CampusLayout(start, base, blank, SiteReservations.EMPTY), 1, false, west);
        walk.go(999);
        assertTrue(walk.canPin());
        Bay bay = walk.entrance.crane(setting).bay;
        assertNotNull(bay);
        CampusFloors next = base.patch(51, bay);
        assertNotNull(next);
        assertTrue(CampusLayout.allowed(start.attach(blank, "Shop", base), blank, SiteReservations.EMPTY, next));
        assertArrayEquals(
            next.encode(),
            CampusFloors.decode(next.encode())
                .encode());
        CampusGantry crane = new CampusGantry(bay.part(next, 0, false));
        int x = start.west + crane.room.x, z = start.north + crane.room.z;
        Survey page = Survey.capture(
            new Pos(0, x + crane.x(-1, -1), 84, z + crane.z(-1, -1)),
            new Pos(0, x + crane.x(6, crane.length), 87, z + crane.z(6, crane.length)),
            q -> q.y == 84 ? Cell.EARTH : Cell.AIR);
        NBTTagCompound save = new NBTTagCompound();
        assertTrue(start.store(save, start.attach(page, "Shop", next)));
        CampusPlan plan = CampusPlan.read((NBTTagCompound) save.copy(), null);
        Choice choice = new Choice(51, 0, setting - 1, CampusFacade.finish(bay, 0), Section.GANTRY);
        CampusFacade wall = CampusFacade.select(plan, page, choice);
        assertNotNull(wall);
        assertNotNull(wall.frame);
        return wall;
    }

    @Test
    public void twoDoorsTwoBeamsAndNoHiddenTargetsInEitherAisle() {
        for (boolean west : new boolean[] { false, true }) for (int i = 1; i <= 2; i++) {
            CampusFacade w = build(west, i, CampusStyle.HYBRID);
            CampusGantry g = w.crane;
            assertEquals(west, g.west);
            assertEquals(i == 1 ? 2 : g.length - 2, g.beam);
            Set<Pos> read = new HashSet<>();
            Bill all = w.review(SiteReservations.EMPTY, p -> {
                assertTrue(read.add(p));
                return w.snapshot(p);
            });
            assertEquals(Issue.CLEAR, all.issue);
            assertEquals(416, read.size());
            assertEquals(34, all.missing.size());
            assertEquals(6, all.lamps);
            assertEquals(1, all.glass);
            Map<Pos, Cell> placed = new HashMap<>();
            CampusTrim trim = new CampusTrim(w.room);
            for (Point point : w.points) {
                assertNull(placed.put(point.pos, point.target));
                assertTrue(read.contains(point.pos));
                assertEquals(-1, trim.side(point.pos.x - w.x, point.pos.z - w.z));
            }
            for (int a = 2; a <= 4; a++) for (int b = 0; b < g.length; b++) for (int k = 1; k <= 2; k++) {
                Pos p = new Pos(0, w.x + g.x(a, b), 84 + k, w.z + g.z(a, b));
                assertTrue(read.contains(p));
                assertFalse(placed.containsKey(p));
                assertEquals(
                    Issue.HEIGHT,
                    w.inspect(q -> q.equals(p) ? Cell.BLOCK.ordinal() : w.snapshot(q), false).issue);
            }
            Bill done = w.inspect(
                p -> placed.containsKey(p) ? placed.get(p)
                    .ordinal() : w.snapshot(p),
                false);
            assertEquals(34, done.done);
            assertTrue(done.missing.isEmpty());
            assertEquals(0, g.next(w, done, 0));
        }
    }

    @Test
    public void guardOldBytesPinsLevelAndWireAgainstSubstitution() {
        CampusFacade near = build(false, 1, CampusStyle.ATRIUM), far = build(false, 2, CampusStyle.ATRIUM);
        assertEquals(26, far.points.size());
        assertNull(CampusFacade.select(near.plan, near.page, far.choice));
        assertFalse(CampusLayout.allowed(near.plan, near.page, SiteReservations.EMPTY, far.plan.floors));
        assertFalse(CampusLayout.allowed(near.plan, near.page, SiteReservations.EMPTY, levels));
        Bay pin = near.room.bay;
        assertNotNull(pin.edit(0, Action.REROUTE).error);
        Bay released = pin.edit(0, Action.PIN).bay;
        assertEquals(0, released.room(0).gantry);
        assertTrue(
            CampusLayout.allowed(near.plan, near.page, SiteReservations.EMPTY, near.plan.floors.patch(51, released)));
        assertNull(near.plan.floors.edit(2, "Low", 87, 4));
        byte[] one = near.plan.floors.encode(), two = far.plan.floors.encode();
        int changes = 0;
        for (int j = 0; j < one.length; j++) if (one[j] != two[j]) {
            byte[] broken = one.clone();
            broken[j] = two[j];
            changes++;
            assertNull(CampusFloors.decode(broken));
        }
        assertEquals(2, changes);
        Request quote = new Request(14, 9, null, null, near.choice, false);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        new Request(14, 10, null, null, far.choice, true).write(buf);
        assertEquals(16, buf.readableBytes());
        Request decoded = CampusDeckSync.decode(8, buf);
        assertTrue(decoded.wall.same(far.choice));
        assertFalse(decoded.matches(quote));
        assertFalse(new Choice(15, 1, 0, far.choice.material, Section.GANTRY).valid());
        assertFalse(new Choice(51, 0, 2, far.choice.material, Section.GANTRY).valid());
        assertFalse(new Choice(20, 0, 0, far.choice.material, Section.GANTRY).valid());
    }

    @Test
    public void returnUsesOpenLandingAndStopsWhenAllAreReserved() {
        CampusFacade wall = build(false, 2, CampusStyle.ATRIUM);
        CampusPlan plan = wall.plan;
        SiteReservations sites = SiteReservations.EMPTY;
        for (CampusWalk.Entry entry : new CampusWalk.Entry[] { CampusWalk.Entry.E6, CampusWalk.Entry.D6,
            CampusWalk.Entry.F6 }) {
            CampusWalk path = CampusWalk.toCrane(new CampusLayout(plan, plan.floors, wall.page, sites), 1);
            assertNotNull(path);
            assertEquals(entry, path.entry);
            assertTrue(path.arrived());
            Pos p = new Pos(0, plan.west + entry.x, 84, plan.north + 85);
            sites = sites.with(PlatformDraft.local(Survey.capture(p, p, q -> Cell.AIR), 0, 0, 0, 1, 1), false);
        }
        assertNull(CampusWalk.toCrane(new CampusLayout(plan, plan.floors, wall.page, sites), 1));
    }

    @Test
    public void fullCheckBeforeFilteringIncludesMarginDoorAndServiceLane() {
        CampusFacade w = build(false, 2, CampusStyle.ATRIUM);
        CampusGantry g = w.crane;
        Survey page = w.page;
        SiteReservations lock = SiteReservations.EMPTY.with(PlatformDraft.local(page, 0, 0, 0, 1, 1), false);
        assertEquals(Issue.LOCK, w.review(lock, p -> { throw new AssertionError(); }).issue);
        Survey shortPage = Survey.capture(page.origin, new Pos(0, w.maxX() - 1, 87, w.maxZ()), p -> Cell.AIR);
        CampusFacade clipped = CampusFacade.select(w.plan, shortPage, w.choice);
        assertNull(clipped.frame);
        assertEquals(Issue.MARGIN, clipped.inspect(p -> { throw new AssertionError(); }, false).issue);
        CampusPaneBookmark mark = new CampusPaneBookmark(w, 20);
        assertTrue(mark.active(1220));
        assertFalse(mark.active(1221));
        assertNull(mark.resolve(w.plan, shortPage));
        assertNotNull(mark.resolve(w.plan, page));
        Point first = w.points.get(0);
        Bill stale = w
            .review(SiteReservations.EMPTY, p -> p.equals(first.pos) ? first.target.ordinal() : w.snapshot(p));
        assertEquals(Issue.RESCAN, stale.issue);
        Bill partial = w.inspect(p -> p.equals(first.pos) ? first.target.ordinal() : w.snapshot(p), false);
        assertEquals(1, partial.done);
        int pass = 0;
        Set<Pos> seen = new HashSet<>();
        for (int n : new int[] { 11, 8, 4, 2 }) {
            pass = g.next(w, partial, pass);
            Bill visible = g.visible(w, partial, pass);
            assertEquals(n, visible.missing.size());
            for (Point p : visible.missing) assertTrue(seen.add(p.pos));
        }
        assertEquals(25, seen.size());
        assertEquals(0, g.next(w, partial, pass));
        for (Cell bad : new Cell[] { Cell.BLOCK, Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE }) {
            Pos hidden = new Pos(0, w.x + g.x(4, 2), 86, w.z + g.z(4, 2));
            Bill failed = w.inspect(p -> p.equals(hidden) ? bad.ordinal() : w.snapshot(p), false);
            assertNotEquals(Issue.CLEAR, failed.issue);
            assertSame(failed, g.visible(w, failed, pass));
            assertTrue(failed.missing.isEmpty());
            assertEquals(0, failed.done);
            Survey occupied = Survey.capture(hidden, hidden, p -> bad);
            assertFalse(
                CampusLayout.allowed(
                    start.attach(occupied, "Shop", levels.style(3, CampusStyle.ATRIUM)),
                    occupied,
                    SiteReservations.EMPTY,
                    w.plan.floors));
        }
    }

    private CampusFacade branch(CampusFacade base, int route) {
        Bay bay = base.room.bay.branch(route).bay;
        CampusFloors draft = base.plan.floors.patch(51, bay);
        assertTrue(CampusLayout.allowed(base.plan, base.page, SiteReservations.EMPTY, draft));
        assertArrayEquals(
            draft.encode(),
            CampusFloors.decode(draft.encode())
                .encode());
        CampusPlan plan = base.plan.attach(base.page, "Shop", draft);
        assertNotNull(plan);
        Choice c = new Choice(
            51,
            0,
            bay.room(0)
                .cranePhase(),
            base.choice.material,
            Section.GANTRY);
        return CampusFacade.select(plan, base.page, c);
    }

    private Survey survey(CampusFacade wall, Map<Pos, Integer> values) {
        return Survey.begin(wall.page.origin, new Pos(0, wall.maxX(), 87, wall.maxZ()))
            .sample(p -> values.getOrDefault(p, wall.snapshot(p)), 416);
    }

    @Test
    public void twoRunsSameTapsBothOrientationsAndOneContinuousFifthPass() {
        for (boolean west : new boolean[] { false, true }) for (int setting : new int[] { 1, 2 }) {
            CampusFacade original = build(west, setting, CampusStyle.ATRIUM);
            CampusFacade low = branch(original, 1), high = branch(original, 2);
            assertNotNull(low);
            assertNotNull(high);
            assertEquals(30, low.points.size());
            assertEquals(32, high.points.size());
            assertEquals(low.points.get(26).pos, high.points.get(26).pos);
            assertEquals(low.points.get(29).pos, high.points.get(31).pos);
            assertEquals(2, high.crane.branch.clearance());
            assertNull(CampusFacade.select(high.plan, high.page, low.choice));
            assertNull(CampusFacade.select(original.plan, original.page, high.choice));
            assertNull(original.room.bay.branch(3).bay);
            assertArrayEquals(original.plan.floors.encode(), branch(high, 0).plan.floors.encode());
            for (CampusFacade wall : new CampusFacade[] { low, high }) {
                Set<Pos> unique = new HashSet<>();
                for (Point point : wall.points) assertTrue(unique.add(point.pos));
                Bill all = wall.review(SiteReservations.EMPTY, wall::snapshot);
                assertEquals(Issue.CLEAR, all.issue);
                assertEquals(19, all.solids());
                assertEquals(wall.points.size() - 26, all.copper);
                assertEquals(5, wall.crane.next(wall, all, 4));
                Bill wires = wall.crane.visible(wall, all, 5);
                assertEquals(all.copper, wires.missing.size());
                assertEquals(0, wires.solids());
                Pos last = null;
                for (Point p : wires.missing) {
                    assertTrue(p.copper);
                    if (last != null) assertEquals(
                        1,
                        Math.abs(p.pos.x - last.x) + Math.abs(p.pos.y - last.y) + Math.abs(p.pos.z - last.z));
                    last = p.pos;
                }
                PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
                new Request(88, 8, null, null, wall.choice, true).write(buf);
                assertEquals(16, buf.readableBytes());
                Request decoded = CampusDeckSync.decode(8, buf);
                assertTrue(decoded.wall.same(wall.choice));
                assertFalse(decoded.matches(new Request(88, 7, null, null, original.choice, false)));
                assertTrue(new CampusPaneBookmark(wall, 2).matches(wall, -1));
            }
            byte[] a = low.plan.floors.encode(), b = high.plan.floors.encode();
            int diff = 0;
            for (int i = 0; i < a.length; i++) if (a[i] != b[i]) {
                byte[] invalid = a.clone();
                invalid[i] = b[i];
                assertNull(CampusFloors.decode(invalid));
                diff++;
            }
            assertEquals(2, diff);
        }
    }

    @Test
    public void raisedRunBypassesPlainObstacleButNeverProtectsALostOrHiddenCell() {
        CampusFacade base = build(false, 2, CampusStyle.ATRIUM);
        CampusFacade low = branch(base, 1), high = branch(base, 2);
        Pos obstacle = low.points.get(27).pos;
        Map<Pos, Integer> map = new HashMap<>();
        map.put(obstacle, Cell.BLOCK.ordinal());
        Survey page = survey(base, map);
        assertEquals(obstacle, low.crane.conflict(base.plan, page));
        assertEquals(Slot.BLOCKED, low.crane.branch.slot(low.plan, page, 3, 1));
        assertEquals(Slot.UNUSED, high.crane.branch.slot(high.plan, page, 3, 1));
        assertEquals(Slot.EMPTY, high.crane.branch.slot(high.plan, page, 3, 2));
        Survey one = Survey.capture(obstacle, obstacle, p -> Cell.UNKNOWN);
        assertEquals(Slot.UNSEEN, low.crane.branch.slot(low.plan, one, 3, 1));
        assertEquals(Slot.UNSEEN, high.crane.branch.slot(high.plan, one, 3, 2));
        assertFalse(CampusLayout.allowed(base.plan, page, SiteReservations.EMPTY, low.plan.floors));
        assertTrue(CampusLayout.allowed(base.plan, page, SiteReservations.EMPTY, high.plan.floors));
        CampusFacade bypass = CampusFacade.select(high.plan, page, high.choice);
        assertEquals(Issue.CLEAR, bypass.review(SiteReservations.EMPTY, bypass::snapshot).issue);
        assertEquals(Issue.RESCAN, bypass.inspect(base::snapshot, false).issue);
        for (Cell bad : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.IDLE, Cell.ACTIVE, Cell.UNSUPPORTED }) {
            map.put(obstacle, bad.ordinal());
            Survey hidden = survey(base, map);
            assertFalse(CampusLayout.allowed(base.plan, hidden, SiteReservations.EMPTY, high.plan.floors));
            CampusFacade refused = CampusFacade.select(high.plan, hidden, high.choice);
            assertEquals(
                Issue.LOCK,
                refused.review(SiteReservations.EMPTY, p -> { throw new AssertionError(); }).issue);
        }
    }

    @Test
    public void savedInsulatedCopperIsCountedOnceAndNeverUnlocksEditsOrOtherFaces() {
        for (boolean west : new boolean[] { true, false }) {
            CampusFacade original = build(west, 2, CampusStyle.ATRIUM);
            CampusFacade high = branch(original, 2);
            Pos startTap = high.points.get(26).pos, bend = high.points.get(27).pos;
            Map<Pos, Integer> map = new HashMap<>();
            map.put(startTap, GalleryCopper.BASE + 2);
            map.put(bend, GalleryCopper.BASE + 1 + (west ? 32 : 8));
            Survey page = survey(high, map);
            CampusLayout view = new CampusLayout(high.plan, high.plan.floors, page, SiteReservations.EMPTY);
            assertTrue(view.protectedArea(high.room));
            assertNotNull(CampusWalk.toCrane(view, 1));
            assertFalse(CampusLayout.allowed(high.plan, page, SiteReservations.EMPTY, original.plan.floors));
            CampusFacade saved = CampusFacade.select(high.plan, page, high.choice);
            Bill bill = saved.review(SiteReservations.EMPTY, saved::snapshot);
            assertEquals(Issue.CLEAR, bill.issue);
            assertEquals(2, bill.done);
            assertEquals(4, bill.copper);
            assertEquals(Slot.COPPER, high.crane.branch.slot(high.plan, page, 2, 1));
            assertEquals(Slot.COPPER, high.crane.branch.slot(high.plan, page, 2, 2));
            assertEquals(Slot.BLOCKED, new GantryBranch(high.crane, 1).slot(high.plan, page, 2, 1));
            assertEquals(2, saved.crane.visible(saved, bill, 5).done);
            assertEquals(Issue.RESCAN, saved.review(SiteReservations.EMPTY, original::snapshot).issue);
            SiteReservations reserve = SiteReservations.EMPTY.with(PlatformDraft.local(page, 0, 0, 0, 1, 1), false);
            assertEquals(Issue.LOCK, saved.review(reserve, p -> { throw new AssertionError(); }).issue);
            Pos other = new Pos(0, bend.x, 87, bend.z);
            map.put(other, Cell.PRIVATE.ordinal());
            Survey denied = survey(high, map);
            assertNull(
                CampusWalk.toCrane(new CampusLayout(high.plan, high.plan.floors, denied, SiteReservations.EMPTY), 1));
            map.remove(other);
            for (int code : new int[] { GalleryCopper.BASE + 2, GalleryCopper.BASE + (west ? 8 : 32),
                Cell.CABLE.ordinal(), GalleryRoute.encodeGlass(0) }) {
                map.put(bend, code);
                CampusFacade bad = CampusFacade.select(high.plan, survey(high, map), high.choice);
                assertEquals(
                    Issue.LOCK,
                    bad.review(SiteReservations.EMPTY, p -> { throw new AssertionError(); }).issue);
            }
        }
    }

    @Test
    public void acceptOnlySixExactBeamAndCableCombinationsEvenOnHighestFloor() {
        for (int phase = 0; phase < 16; phase++) {
            Choice choice = new Choice(267, 0, phase, com.gtie.forge.PlatformDraft.Finish.BRICK, Section.GANTRY);
            PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            new Request(88, 8, null, null, choice, false).write(buf);
            Request decoded = CampusDeckSync.decode(7, buf);
            if (phase == 0 || phase == 1 || phase == 4 || phase == 5 || phase == 8 || phase == 9) {
                assertNotNull(decoded);
                assertTrue(choice.same(decoded.wall));
            } else assertNull(decoded);
        }
    }
}
