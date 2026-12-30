package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusService.Route;
import com.gtie.forge.CampusStair.Step;
import com.gtie.forge.CampusWalk.Entry;
import com.gtie.forge.Survey.Cell;

public final class CampusApproachTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, -1, 80, -49));
    private static final CampusFloors MAIN = CampusFloors.EMPTY.edit(0, "Workshop", 80, 5);

    private static Pos pos(int x, int y, int z) {
        return new Pos(0, PLAN.west + x, y, PLAN.north + z);
    }

    private static CampusFloors pinned(int id, boolean alongX) {
        Bay bay = CampusRooms.layout(MAIN, id)
            .window(0, 1).bay.edit(0, Action.PIN).bay;
        if (bay.room(0)
            .alongX() != alongX) bay = bay.edit(0, Action.REROUTE).bay;
        return MAIN.patch(id, bay);
    }

    private static CampusService service(int id, CampusFloors floors, Survey page) {
        CampusLayout layout = new CampusLayout(PLAN, floors, page, SiteReservations.EMPTY);
        CampusAvenue road = new CampusAvenue(layout);
        assertTrue(road.choose(id));
        return new CampusService(layout, road.current());
    }

    private static Survey door(int top) {
        return Survey.capture(pos(49, 80, 115), pos(80, top, 143), p -> p.y == 80 ? Cell.EARTH : Cell.AIR);
    }

    private static void check(Route r) {
        assertTrue(r.issue, r.cover > 0);
        assertTrue(r.path.size() <= 192);
        assertTrue(r.tentative());
        assertEquals(r.hatch.x, r.path.get(r.cover).part.x);
        assertEquals(r.hatch.z, r.path.get(r.cover).part.z);
        Part prev = null;
        int gate = 0, missing = 0;
        for (Step s : r.path) {
            assertFalse(s.blocked);
            if (s.unknown) missing++;
            Part p = s.part;
            assertEquals(2, p.width);
            assertEquals(2, p.depth);
            if (prev != null) assertEquals(1, Math.abs(p.x - prev.x) + Math.abs(p.z - prev.z));
            assertFalse(p.meets(52, 98, 14, 18));
            assertFalse(p.meets(78, 98, 14, 18));
            if (p.meets(48, 94, 48, 2)) {
                assertTrue(p.x >= 70 && p.x <= 73);
                gate++;
            }
            prev = p;
        }
        assertTrue(gate >= 3);
        assertEquals(missing, r.missing);
    }

    @Test
    public void twoDoorsBothOrientationsAndEveryPresetReachBothHatches() {
        Survey page = door(82);
        for (int id : new int[] { 30, 31 }) {
            for (boolean alongX : new boolean[] { false, true }) {
                CampusService s = service(id, pinned(id, alongX), page);
                assertEquals(!alongX, s.approach.transverse);
                for (Entry e : new Entry[] { Entry.D6, Entry.F6 }) {
                    s.choose(e);
                    check(s.route);
                    assertEquals("scanShop", s.route.issue);
                    assertFalse(s.route.reached);
                }
            }
            for (CampusStyle style : CampusStyle.values()) {
                CampusService s = service(id, MAIN.style(7, style), page);
                if (style == CampusStyle.HYBRID) assertEquals("pinFirst", s.route.issue);
                else check(s.route);
            }
        }
    }

    @Test
    public void navigateSeamsAndReportTheFirstUnsampledCellIncludingTheUpperCourse() {
        CampusFloors west = pinned(30, true);
        CampusService s = service(30, west, door(82));
        Route r = s.option(Entry.F6);
        assertTrue(r.current().x + PLAN.west < 0);
        assertTrue(r.current().z + PLAN.north > 0);
        assertNull(r.gap());
        assertEquals(-1, r.nearest(1, 1));
        assertEquals(r.cover, r.nearest(86, 86));
        assertEquals(0, r.nearest(r.current().x + 1, r.current().z + 1));
        assertTrue(r.jump(r.firstGap()));
        assertEquals(PLAN.north + 114, r.gap().z);
        assertEquals(81, r.gap().y);
        assertTrue(r.jump(0));
        int changes = 0;
        while (r.nextSector() >= 0) {
            int sector = r.sector(r.index);
            assertTrue(r.jump(r.nextSector()));
            assertTrue(r.sector(r.index) != sector);
            changes++;
        }
        assertTrue(changes >= 4);
        assertTrue(r.current().x + PLAN.west >= 0);
        assertTrue(r.current().z + PLAN.north < 0);
        s.choose(Entry.D6);
        assertEquals(0, s.route.index);
        s.choose(Entry.F6);
        assertSame(r, s.route);
        assertTrue(s.route.index > 0);
        Route low = service(30, west, door(81)).route;
        assertEquals(0, low.firstGap());
        assertEquals(82, low.gap().y);
    }

    @Test
    public void resurveyCornersCoverAllMissingPadsAndOverlapAtEverySplit() {
        for (Entry entry : new Entry[] { Entry.D6, Entry.F6 }) {
            // Leave Z=0 outside this page so that the first proposed scan must cross it.
            Survey threshold = Survey.capture(pos(49, 80, 130), pos(80, 82, 143), p -> Cell.AIR);
            CampusService s = service(30, pinned(30, true), threshold);
            Route r = s.option(entry);
            int next = r.firstGap(), count = 0;
            boolean crossesZero = false;
            for (CampusApproach.Patch patch : CampusApproach.patches(r, PLAN)) {
                assertEquals(next, patch.first);
                assertTrue(Survey.begin(patch.from, patch.to) != null);
                assertEquals(80, patch.from.y);
                assertEquals(82, patch.to.y);
                if (patch.from.z < 0 && patch.to.z >= 0) crossesZero = true;
                for (int i = patch.first - 1; i <= patch.last; i++) {
                    Part p = r.path.get(i).part;
                    assertTrue(PLAN.west + p.x >= patch.from.x && PLAN.west + p.x + 1 <= patch.to.x);
                    assertTrue(PLAN.north + p.z >= patch.from.z && PLAN.north + p.z + 1 <= patch.to.z);
                }
                next = patch.last + 1;
                count++;
            }
            assertTrue(crossesZero);
            assertTrue(count >= 2);
            assertEquals(r.path.size(), next);
            assertEquals(0, r.index);
            assertTrue(r.tentative());
        }
    }

    @Test
    public void anOccupiedThresholdAndAClosedGateCannotEarnAConnection() {
        CampusFloors west = pinned(30, true);
        Survey blocked = Survey.capture(pos(67, 81, 132), pos(67, 82, 132), p -> p.y == 82 ? Cell.BLOCK : Cell.AIR);
        Route door = service(30, west, blocked).route;
        assertEquals("blockedDoor", door.issue);
        assertFalse(door.reached);
        assertEquals(-1, door.cover);
        for (Cell c : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.BLOCK }) {
            Survey closed = Survey.capture(pos(70, 82, 95), pos(74, 82, 95), p -> c);
            CampusService s = service(30, west, closed);
            for (Entry e : new Entry[] { Entry.D6, Entry.F6 }) {
                Route r = s.option(e);
                assertEquals("blockedHatch", r.issue);
                assertFalse(ServiceScene.onFloor(r));
                assertEquals(-1, r.cover);
            }
        }
    }

    @Test
    public void compareSameFaceAroundBlockedLandingThenFollowItAtEyeHeight() {
        Survey shop = Survey.begin(pos(49, 80, 78), pos(80, 87, 95))
            .sample(p -> {
                if (p.x == PLAN.west + 57 && p.z == PLAN.north + 85 && p.y == 82) return Cell.BLOCK.ordinal();
                if (p.x == PLAN.west + 66 && p.z == PLAN.north + 87 && p.y == 81)
                    return MachineFaces.encode(Cell.ACTIVE, SOUTH, WEST);
                return 0;
            }, 8192);
        CampusService s = service(30, pinned(30, true), shop);
        assertEquals(Entry.F6, s.route.entry);
        Route blocked = s.option(Entry.D6);
        assertEquals("blockedHatch", blocked.issue);
        assertSame(blocked.hatch, blocked.stop);
        for (boolean outlet : new boolean[] { false, true }) {
            Route r = s.route;
            assertTrue(r.issue, r.reached);
            check(r);
            ServiceScene scene = new ServiceScene(s);
            do {
                scene.update();
                assertTrue(ServiceScene.onFloor(r));
                assertFalse(scene.boxes.isEmpty());
                assertTrue(scene.boxes.size() < 3000);
            } while (r.jump(r.index + 1));
            assertEquals(outlet ? CampusWalk.EAST : CampusWalk.NORTH, scene.heading);
            int[] image = new int[GalleryRenderer.W * GalleryRenderer.H];
            new GalleryRenderer(scene).paint(image, scene.x, scene.z, scene.heading);
            int tint = outlet ? ServiceScene.OUTPUT_LED : GalleryScene.CYAN;
            assertTrue(
                java.util.Arrays.stream(image)
                    .filter(c -> (c & 0xffffff) == tint)
                    .count() > 400);
            s.switchFace();
            assertNotSame(r, s.route);
            assertEquals(0, s.route.index);
        }
    }
}
