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
}
