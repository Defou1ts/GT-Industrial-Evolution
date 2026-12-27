package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.DOWN;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.function.ToIntFunction;

import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusService.Route;
import com.gtie.forge.CampusStair.Step;
import com.gtie.forge.CampusWalk.Entry;
import com.gtie.forge.Survey.Cell;

public final class CampusServiceTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, 0, 80, 0));
    private static final CampusFloors LEVELS = CampusFloors.EMPTY.edit(0, "Shop", 80, 5)
        .edit(1, "Gallery", 85, 5);
    private static final int ACTIVE = MachineFaces.encode(Cell.ACTIVE, SOUTH, WEST);

    private static Pos pos(int x, int y, int z) {
        return new Pos(0, PLAN.west + x, y, PLAN.north + z);
    }

    private static Survey scan(ToIntFunction<Pos> reader) {
        return Survey.begin(pos(49, 80, 78), pos(80, 87, 95))
            .sample(p -> reader.applyAsInt(new Pos(0, p.x - PLAN.west, p.y, p.z - PLAN.north)), 8192);
    }

    private static CampusLayout layout(Survey page) {
        return new CampusLayout(PLAN, LEVELS, page, SiteReservations.EMPTY);
    }

    private static CampusService service(Survey page) {
        return new CampusService(layout(page), 1, Entry.D6);
    }

    @Test
    public void leaveBeforeTheSharedLandingAndStayOnTheChosenCore() {
        Survey page = scan(p -> p.x == 72 && p.z == 85 && p.y == 86 ? Cell.BLOCK.ordinal() : 0);
        CampusLayout l = layout(page);
        for (Entry e : new Entry[] { Entry.D6, Entry.F6 }) {
            CampusStair stair = new CampusStair(l, e == Entry.F6);
            assertTrue(stair.obstacle > stair.top);
            assertNull(stair.exit());
            while (stair.advance(1, true) && stair.exit() == null) assertTrue(stair.index < stair.top);
            assertEquals(e, stair.exit());
            for (boolean plants : new boolean[] { false, true }) {
                CampusWalk view = new CampusWalk(l, 1, plants, false, e);
                assertEquals(stair.current().part.x, view.current().x);
                assertEquals(stair.current().part.z, view.current().z);
                assertEquals(stair.current().part.y, view.current().y);
                assertEquals(-1, view.route.obstruction);
                assertEquals(plants == (e == Entry.F6), view.route == view.direct);
                for (Step step : view.route.path) assertFalse(step.part.meets(72, 85, 1, 1));
                view.go(900);
                assertTrue(view.arrived());
                if (!plants) assertEquals(e, view.switchDoor().entry);
            }
            stair.index = stair.end();
            assertNull(stair.exit());
        }
        CampusWalk center = new CampusWalk(l, 1, false);
        assertEquals(-1, center.route.end());
        assertFalse(center.canPin());
    }

    @Test
    public void descendToHatchAndInspectBothFacesAcrossZero() {
        Survey page = scan(p -> p.x == 66 && p.z == 87 && p.y == 81 ? ACTIVE : 0);
        CampusService s = service(page);
        assertEquals(1, s.machines.size());
        assertEquals(pos(66, 81, 87), s.position(s.target()));
        for (ForgeDirection d : new ForgeDirection[] { SOUTH, WEST }) {
            Route r = s.route;
            assertTrue(r.reached);
            assertFalse(r.tentative());
            assertEquals(d, s.face());
            assertEquals(85, r.current().y);
            assertTrue(r.jump(r.cover));
            assertEquals(57, r.current().x);
            assertEquals(80, r.current().y);
            assertTrue(r.jump(r.path.size() - 1));
            assertTrue(
                r.current()
                    .meets(66 + 2 * d.offsetX, 87 + 2 * d.offsetZ, 1, 1));
            assertTrue(PLAN.west + r.current().x + 1 >= 0);
            assertFalse(r.jump(r.path.size()));
            assertFalse(r.jump(-1));
            for (int i = 1; i < r.path.size(); i++) {
                Part a = r.path.get(i - 1).part, b = r.path.get(i).part;
                assertTrue(a.y >= b.y && a.y - b.y <= 1);
                assertFalse(b.meets(65, 86, 3, 3));
                assertFalse(b.meets(60, 60, 24, 24));
                if (i > r.cover) assertEquals(1, Math.abs(a.x - b.x) + Math.abs(a.z - b.z));
            }
            s.switchFace();
        }
        s.choose(Entry.F6);
        assertTrue(s.route.reached);
        assertTrue(s.route.tentative());
        assertTrue(s.route.path.size() <= 47 * 47 + 40);
    }

    @Test
    public void neverSkipAClosedCoreOrAReservedLanding() {
        Survey page = scan(
            p -> p.x == 66 && p.z == 87 && p.y == 81 ? ACTIVE
                : p.x == 54 && p.z == 92 && p.y == 81 ? Cell.PRIVATE.ordinal() : 0);
        CampusService s = service(page);
        assertFalse(s.route.reached);
        assertEquals("stairBlocked", s.route.issue);
        assertEquals(-1, s.route.cover);
        s.choose(Entry.E6);
        assertEquals(Entry.F6, s.route.entry);
        assertTrue(s.route.reached);
        Survey flat = Survey.capture(pos(55, 80, 82), pos(62, 80, 89), p -> Cell.AIR);
        SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(flat, 0, 0, 0, 8, 8), false);
        CampusLayout l = new CampusLayout(PLAN, LEVELS, page, sites);
        CampusService locked = new CampusService(l, 1, Entry.D6);
        assertTrue(locked.route.path.isEmpty());
        assertFalse(locked.route.jump(0));
        assertFalse(new CampusWalk(l, 1, false, false, Entry.D6).arrived());
    }

    @Test
    public void lastTwoCellsHeadroomAndAlternativesAreCheckedOnTheCurrentPage() {
        for (Cell obstruction : new Cell[] { Cell.BLOCK, Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED, Cell.ACTIVE }) {
            Survey page = scan(
                p -> p.x == 64 && p.z == 87 && p.y == 81 ? ACTIVE
                    : p.x == 64 && p.z == 88 && p.y == 82 ? obstruction.ordinal() : 0);
            CampusService s = service(page);
            assertEquals("faceBlocked", s.route.issue);
            assertEquals(0, PLAN.west + s.route.stop.x);
            assertFalse(s.route.reached);
            assertEquals(s.route.cover, s.route.path.size() - 1);
            s.switchFace();
            assertTrue(s.route.reached);
        }
        CampusService noAccess = service(
            scan(
                p -> p.x == 65 && p.z == 87 && p.y == 81 ? ACTIVE
                    : p.x == 65 && p.z == 89 && p.y == 82 ? Cell.BLOCK.ordinal() : 0));
        assertFalse(noAccess.route.reached);
        assertEquals("noAisle", noAccess.route.issue);
        CampusService bypass = service(
            scan(
                p -> p.x == 69 && p.z == 87 && p.y == 81 ? ACTIVE
                    : p.x == 64 && p.z >= 84 && p.z <= 90 && p.y == 82 ? Cell.BLOCK.ordinal() : 0));
        assertTrue(bypass.route.reached);
        assertFalse(bypass.route.tentative());
        for (Step step : bypass.route.path) assertFalse(step.part.meets(64, 84, 1, 7));
    }

    @Test
    public void allowOnlyCurrentReadableFloorMachinesAndReportUnseenAndVerticalPorts() {
        Survey page = scan(
            p -> p.y == 81 && p.z == 87 && p.x == 65 ? ACTIVE
                : p.y == 81 && p.z == 89 && p.x == 77 ? MachineFaces.encode(Cell.IDLE, EAST, DOWN)
                    : p.y == 83 && p.z == 87 && p.x == 63 ? ACTIVE
                        : p.y == 81 && p.z == 88 && p.x == 73 ? Cell.PRIVATE.ordinal() : 0);
        CampusService s = service(page);
        assertEquals(2, s.machines.size());
        s.next(-1);
        assertEquals(EAST, s.face());
        s.switchFace();
        assertEquals("verticalFace", s.route.issue);
        assertFalse(s.route.reached);
        s.next(1);
        assertEquals(WEST, s.face());
        CampusPlan archive = PLAN.attach(page, "West", LEVELS);
        Survey other = scan(p -> 0);
        CampusService reopened = new CampusService(
            new CampusLayout(archive, LEVELS, other, SiteReservations.EMPTY),
            1,
            Entry.D6);
        assertTrue(reopened.machines.isEmpty());
        assertEquals("scanShop", reopened.route.issue);
        Survey narrow = Survey.begin(pos(66, 81, 87), pos(66, 81, 87))
            .sample(p -> ACTIVE, 1);
        CampusService preview = service(narrow);
        assertTrue(preview.route.faceMissing);
        assertTrue(preview.route.tentative());
        assertFalse(preview.route.faceBlocked);
        CampusFloors extra = LEVELS.edit(2, "Roof", 90, 4);
        assertEquals(
            "serviceLevel",
            new CampusService(new CampusLayout(PLAN, extra, page, SiteReservations.EMPTY), 2, Entry.D6).route.issue);
    }

    @Test
    public void walkFromTheLowerLandingAndLookStraightAtEachSurveyedPort() {
        CampusService s = service(scan(p -> p.x == 66 && p.z == 87 && p.y == 81 ? ACTIVE : 0));
        for (boolean output : new boolean[] { false, true }) {
            Route r = s.route;
            ServiceScene scene = new ServiceScene(s);
            GalleryRenderer view = new GalleryRenderer(scene);
            assertFalse(ServiceScene.onFloor(r));
            assertTrue(r.jump(r.cover - 2));
            scene.update();
            assertEquals(CampusWalk.EAST, scene.heading);
            assertFalse(scene.boxes.isEmpty());
            int[] pixels = new int[GalleryRenderer.W * GalleryRenderer.H];
            view.paint(pixels, scene.x, scene.z, scene.heading);
            assertTrue((pixels[pixels.length - 1] >> 16 & 255) < 128);
            assertTrue(
                java.util.Arrays.stream(pixels)
                    .anyMatch(c -> (c & 0xffffff) == GalleryScene.GOLD));
            while (r.jump(r.index + 1)) {
                scene.update();
                assertTrue(scene.boxes.size() < 3000);
                assertTrue(scene.x >= r.current().x && scene.x < r.current().x + 2);
                assertTrue(scene.z >= r.current().z && scene.z < r.current().z + 2);
            }
            assertEquals(output ? CampusWalk.EAST : CampusWalk.NORTH, scene.heading);
            view.paint(pixels, scene.x, scene.z, scene.heading);
            int tint = output ? ServiceScene.OUTPUT_LED : GalleryScene.CYAN;
            assertTrue(
                java.util.Arrays.stream(pixels)
                    .filter(c -> (c & 0xffffff) == tint)
                    .count() > 400);
            assertTrue(r.jump(0));
            scene.update();
            assertTrue(scene.boxes.isEmpty());
            s.switchFace();
        }
    }
}
