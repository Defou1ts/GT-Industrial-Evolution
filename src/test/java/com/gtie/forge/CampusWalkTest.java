package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.Survey.Cell;

public final class CampusWalkTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, 0, 80, 0));
    private static final CampusFloors LEVELS = CampusFloors.EMPTY.edit(0, "Shop", 80, 5)
        .edit(1, "Галерея", 85, 5);

    private static Pos at(int x, int y, int z) {
        return new Pos(0, PLAN.west + x, y, PLAN.north + z);
    }

    private static Survey sample(int x, int z, Cell value) {
        Pos p = at(x, 86, z);
        return Survey.capture(p, p, v -> value);
    }

    private static CampusLayout layout(CampusFloors levels, Survey page) {
        return new CampusLayout(PLAN, levels, page, SiteReservations.EMPTY);
    }

    @Test
    public void bothLandingsReachTheTwoEntrancesUsingContinuousTwoWidePaths() {
        CampusLayout model = layout(LEVELS, sample(9, 8, Cell.AIR));
        for (boolean east : new boolean[] { false, true }) {
            CampusStair stair = new CampusStair(model, east);
            while (stair.advance(1, true)) assertTrue(stair.index <= stair.end());
            assertEquals(85, stair.current().part.y);
            for (boolean terrace : new boolean[] { false, true }) {
                CampusWalk view = new CampusWalk(model, stair.upper, terrace);
                assertEquals(terrace ? 79 : 57, view.nextStop());
                assertEquals(terrace ? 90 : 57, view.direct.end());
                for (CampusWalk.Route route : new CampusWalk.Route[] { view.direct, view.detour }) {
                    view.select(route);
                    assertEquals(stair.current().part.x, view.current().x);
                    assertEquals(stair.current().part.z, view.current().z);
                    assertEquals(route.path.size(), route.missing);
                    assertTrue(route.path.size() < 160);
                    assertEquals(-1, route.obstruction);
                    for (int i = 1; i < route.path.size(); i++) {
                        Part prev = view.current();
                        assertTrue(view.move(1, false));
                        Part next = view.current();
                        assertEquals(1, Math.abs(prev.x - next.x) + Math.abs(prev.z - next.z));
                        assertEquals(2, next.width);
                        assertEquals(2, next.depth);
                        assertFalse(next.meets(60, 60, 24, 24));
                    }
                    assertTrue(view.arrived());
                    assertEquals(!terrace, view.canPin());
                    assertEquals(terrace ? 132 : 36, view.current().x);
                    assertEquals(terrace ? 87 : 78, view.current().z);
                    assertEquals(CampusWalk.SOUTH, view.heading);
                    while (view.move(-1, true)) assertTrue(route.path.get(view.index).landing);
                    assertEquals(0, view.index);
                    assertFalse(view.move(0, true));
                }
            }
        }
    }

    @Test
    public void officeAtZeroClosesWestSpanAndOneCoreButTheFarSideRemainsOpen() {
        assertEquals(0, at(64, 86, 85).x);
        for (Cell c : new Cell[] { Cell.ACTIVE, Cell.PRIVATE, Cell.UNKNOWN, Cell.NETWORK, Cell.UNSUPPORTED }) {
            CampusLayout model = layout(LEVELS, sample(64, 85, c));
            assertTrue(new CampusStair(model, false).obstacle >= 0);
            assertEquals(-1, new CampusStair(model, true).obstacle);
            CampusWalk view = new CampusWalk(model, 1, false);
            assertEquals(111, view.detour.end());
            assertTrue(view.route == view.detour);
            view.go(500);
            assertTrue(view.arrived());
            view.select(view.direct);
            view.go(500);
            assertFalse(view.arrived());
            assertFalse(view.canPin());
            assertEquals(66, view.current().x);
            assertFalse(view.move(1, true));
            assertFalse(view.move(1, false));
        }
    }

    @Test
    public void headroomAndReservationsCannotBeSkippedOrReplacedWithArchivedCoverage() {
        Survey page = Survey
            .capture(at(50, 86, 70), at(58, 87, 74), q -> q.x == PLAN.west + 53 && q.y == 87 ? Cell.BLOCK : Cell.AIR);
        CampusWalk view = new CampusWalk(layout(LEVELS, page), 1, false);
        for (CampusWalk.Route route : new CampusWalk.Route[] { view.direct, view.detour }) {
            assertTrue(route.obstruction > 0);
            assertTrue(route.missing < route.path.size());
            view.select(route);
            view.go(999);
            assertEquals(54, view.current().x);
            assertFalse(view.canPin());
        }
        CampusPlan archive = PLAN.attach(page, "Works", LEVELS);
        Survey other = sample(6, 9, Cell.AIR);
        CampusWalk historical = new CampusWalk(
            new CampusLayout(archive, LEVELS, other, SiteReservations.EMPTY),
            1,
            false);
        assertEquals(historical.route.path.size(), historical.route.missing);
        Survey flat = Survey.capture(at(46, 85, 70), at(53, 85, 77), q -> Cell.AIR);
        SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(flat, 0, 0, 0, 8, 8), false);
        CampusWalk reserved = new CampusWalk(new CampusLayout(PLAN, LEVELS, other, sites), 1, false);
        assertTrue(reserved.direct.obstruction > 0 && reserved.detour.obstruction > 0);
        CampusFloors low = CampusFloors.EMPTY.edit(0, "One", 80, 5)
            .edit(1, "Two", 85, 2)
            .edit(2, "Low", 87, 3);
        CampusWalk noHeadroom = new CampusWalk(layout(low, other), 1, true);
        assertEquals(0, noHeadroom.direct.obstruction);
        assertFalse(noHeadroom.move(1, true));
        assertFalse(noHeadroom.arrived());
    }

    @Test
    public void materializedExitSurvivesRestartRespectsAlternateDoorsAndRefusesStalePins() {
        Survey page = sample(3, 4, Cell.AIR);
        CampusWalk view = new CampusWalk(layout(LEVELS, page), 1, false);
        view.go(999);
        assertTrue(view.canPin());
        assertEquals(51, view.entrance.id);
        assertEquals(29, view.entrance.room(0).access);
        CampusFloors pinned = LEVELS.patch(view.entrance.id, view.entrance);
        CampusPlan old = PLAN.attach(page, "West", LEVELS);
        assertTrue(CampusLayout.allowed(old, page, SiteReservations.EMPTY, pinned));
        assertFalse(CampusLayout.allowed(old, sample(36, 76, Cell.ACTIVE), SiteReservations.EMPTY, pinned));
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(PLAN.store(owner, old));
        assertTrue(old.store(owner, old.attach(page, "West", pinned)));
        assertFalse(old.store(owner, old.attach(page, "West", LEVELS)));
        CampusPlan reopened = CampusPlan.read((NBTTagCompound) owner.copy(), null);
        assertArrayEquals(pinned.encode(), reopened.floors.encode());
        CampusWalk again = new CampusWalk(layout(reopened.floors, page), 1, false);
        again.go(999);
        assertTrue(again.arrived());
        assertFalse(again.canPin());
        assertEquals(36, again.current().x);
        Bay alt = view.entrance.edit(0, Action.REROUTE).bay;
        assertTrue(
            alt.room(0)
                .alongX());
        CampusWalk switched = new CampusWalk(layout(pinned.patch(51, alt), page), 1, false);
        switched.go(999);
        assertEquals(30, switched.current().x);
        assertEquals(CampusWalk.EAST, switched.heading);
        CampusLayout privateShop = layout(pinned, sample(36, 80, Cell.PRIVATE));
        CampusWalk suppressed = new CampusWalk(privateShop, 1, false);
        assertNull(suppressed.foundry);
        suppressed.go(999);
        assertFalse(suppressed.arrived());
        CampusWalk garden = new CampusWalk(privateShop, 1, true);
        garden.go(999);
        assertTrue(garden.arrived());
    }

    @Test
    public void compareTwoWallsWithoutChangingPinsAndFindTheRemainingOpenDoor() {
        Survey page = sample(3, 4, Cell.AIR);
        CampusWalk view = new CampusWalk(layout(LEVELS, page), 1, false);
        view.select(view.detour);
        view.move(1, true);
        CampusWalk side = view.switchDoor();
        assertTrue(side.route == side.detour);
        assertEquals(view.current().x, side.current().x);
        assertTrue(side.sideDoor());
        side.go(999);
        assertTrue(side.canPin());
        assertEquals(30, side.current().x);
        assertEquals(84, side.current().z);
        CampusWalk north = side.switchDoor();
        assertTrue(north.arrived());
        assertFalse(north.sideDoor());
        assertEquals(36, north.current().x);
        assertEquals(78, north.current().z);
        Survey barrier = Survey.capture(at(30, 86, 75), at(43, 87, 75), q -> Cell.BLOCK);
        CampusWalk alternate = new CampusWalk(layout(LEVELS, barrier), 1, false);
        assertTrue(alternate.sideDoor());
        assertNull(alternate.alternative);
        alternate.go(999);
        assertTrue(alternate.canPin());
        CampusWalk pinned = new CampusWalk(layout(LEVELS.patch(51, north.entrance), barrier), 1, false);
        assertTrue(pinned == pinned.switchDoor());
        assertTrue(pinned.route.obstruction > 0);
        assertFalse(pinned.sideDoor());
        CampusFloors shortRoom = CampusFloors.EMPTY.edit(0, "One", 80, 4)
            .edit(1, "Two", 85, 2);
        assertEquals(-1, new CampusWalk(layout(shortRoom, page), 1, true).route.end());
    }

    @Test
    public void inspectCascadeStopAtHeadObstructionAndWalkBackToGreenhouse() {
        for (boolean blocked : new boolean[] { false, true }) {
            Survey page = sample(133, 85, blocked ? Cell.BLOCK : Cell.AIR);
            CampusWalk view = new CampusWalk(layout(LEVELS, page), 1, true);
            for (CampusWalk.Route route : new CampusWalk.Route[] { view.direct, view.detour }) {
                view.select(route);
                view.go(view.nextStop());
                assertEquals(76, view.current().z);
                assertFalse(view.arrived());
                view.go(view.nextStop());
                assertEquals(blocked ? 83 : 87, view.current().z);
                assertEquals(!blocked, view.arrived());
                assertFalse(view.move(1, true));
                view.go(view.nextStop());
                assertEquals(76, view.current().z);
            }
        }
    }

    @Test
    public void eachFinishChangesTheProjectionWhileKeepingTheDoorwayClear() {
        Survey page = sample(3, 4, Cell.AIR);
        CampusWalk view = new CampusWalk(layout(LEVELS, page), 1, false);
        int[] a = new int[GalleryRenderer.W * GalleryRenderer.H], b = new int[a.length];
        new GalleryRenderer(view).paint(a, 37, 79, CampusWalk.SOUTH);
        for (Action action : new Action[] { Action.WALL, Action.LIGHT, Action.GLASS, Action.PLANTS }) {
            Bay edited = view.foundry.bay.edit(0, action).bay;
            CampusWalk updated = new CampusWalk(layout(LEVELS.patch(51, edited), page), 1, false);
            updated.go(999);
            assertTrue(updated.canPin());
            assertEquals(29, updated.entrance.room(0).access);
            new GalleryRenderer(updated).paint(b, 37, 79, CampusWalk.SOUTH);
            assertFalse(action.name(), Arrays.equals(a, b));
            assertTrue(updated.entrance.edit(0, action).error != null);
        }
    }

    @Test
    public void roomAndGreenhouseViewsAreDistinctBoundedAndReproducible() {
        CampusLayout model = layout(LEVELS, sample(2, 2, Cell.AIR));
        int[] a = new int[GalleryRenderer.W * GalleryRenderer.H], b = new int[a.length];
        for (boolean terrace : new boolean[] { false, true }) {
            CampusWalk walk = new CampusWalk(model, 1, terrace);
            assertNotNull(walk.entrance);
            assertTrue(new GalleryScene(walk).boxes.size() <= 2200);
            GalleryRenderer renderer = new GalleryRenderer(walk);
            renderer.paint(a, 73, 86, CampusWalk.NORTH);
            walk.go(999);
            for (int dir = 0; dir < 4; dir++) {
                renderer.paint(b, walk.current().x + 1, walk.current().z + 1, dir);
                assertFalse(Arrays.equals(a, b));
                for (int pixel : b) assertEquals(255, pixel >>> 24);
            }
            renderer.paint(b, 73, 86, CampusWalk.NORTH);
            assertArrayEquals(a, b);
        }
    }
}
