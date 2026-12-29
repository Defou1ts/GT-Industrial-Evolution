package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusSection.Walls;
import com.gtie.forge.CampusStreet.Entrance;
import com.gtie.forge.GalleryScene.Box;
import com.gtie.forge.Survey.Cell;

public final class CampusStreetTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, 8, 80, 8));
    private static final CampusFloors START = CampusFloors.EMPTY.edit(0, "Works", 80, 7)
        .style(3, CampusStyle.ATRIUM);
    private static final Survey PAGE = Survey.capture(new Pos(0, 6, 80, 6), new Pos(0, 9, 82, 9), p -> Cell.ACTIVE);
    private final int[] pixels = new int[CampusSection.WIDTH * CampusSection.HEIGHT];
    private final float[] depth = new float[pixels.length];

    private static CampusPair pair(boolean pin) {
        Bay bay = CampusRooms.generated(START, 13)
            .trim(1, 6, false).bay.trim(0, 1, false).bay.edit(1, Action.INTERIOR).bay;
        if (pin) bay = bay.edit(1, Action.PIN).bay;
        CampusLayout layout = new CampusLayout(PLAN, START.patch(13, bay), PAGE, SiteReservations.EMPTY);
        for (Part p : layout.parts)
            if (p.bay != null && p.room() && p.bay.id == 13 && p.slot == 1) return new CampusPair(layout, p);
        throw new AssertionError("Missing room");
    }

    @Test
    public void bothEntrancesLeadToTheSavedThresholdsAcrossNegativeSeams() {
        CampusPair pair = pair(true);
        Part a = pair.anchor, b = pair.other();
        assertTrue(
            a.roomData()
                .pinned());
        assertEquals(4, a.number);
        assertEquals(3, b.number);
        assertEquals(18, a.width);
        byte[] before = START.patch(13, a.bay)
            .encode();
        int start = CampusStreet.initial(a, b);
        CampusStreet view = new CampusStreet(a, b, a, Walls.CLOSED, start, false);
        assertNull(view.pick(0, 0));
        view.paint(pixels, depth);
        assertEquals(-35, PLAN.west + view.first.door.x);
        assertEquals(-12, PLAN.north + view.first.door.z);
        assertEquals(-11, PLAN.north + view.first.door.lastZ);
        assertEquals(-21, PLAN.west + view.second.door.x);
        assertEquals(-20, PLAN.west + view.second.door.lastX);
        assertEquals(3, PLAN.north + view.second.door.z);
        for (Entrance e : new Entrance[] { view.first, view.second }) {
            assertTrue("visible " + e.room.number, e.shown());
            assertSame(e.room, view.pick(e.left + 11, e.top + 7));
            assertFalse(e.hit(e.left - 1, e.top));
            assertFalse(e.hit(e.left, e.top + CampusStreet.LABEL_H));
            CampusStreet closer = new CampusStreet(a, b, e.room, Walls.CLOSED, start, true);
            closer.paint(pixels, depth);
            assertEquals(2 * e.inward, closer.bearing);
            Entrance mark = closer.entrance(e.room);
            assertTrue(mark.shown());
            assertEquals(CampusCamera.WIDTH / 2, mark.left + 11, 1);
            assertTrue(depth[158 * StreetLens.WIDTH + StreetLens.WIDTH / 2] > 5);
        }
        assertArrayEquals(
            before,
            START.patch(13, a.bay)
                .encode());
    }

    @Test
    public void orbitCutAndDuskKeepSameGeometryAndCannotPickHiddenDoors() {
        CampusPair pair = pair(false);
        Part a = pair.anchor, b = pair.other();
        Set<Integer> frames = new HashSet<>();
        for (int i = 0; i < 8; i++) for (Walls walls : Walls.values()) {
            CampusStreet street = new CampusStreet(a, b, a, walls, i, false);
            street.paint(pixels, depth);
            assertTrue(frames.add(Arrays.hashCode(pixels)));
            float[] daytime = depth.clone();
            if (walls == Walls.CLOSED && i == (CampusPair.inward(a) * 2 + 4) % 8) assertFalse(street.first.shown());
            street.sectors = true;
            street.paint(pixels, depth);
            assertTrue(frames.add(Arrays.hashCode(pixels)));
            assertArrayEquals(daytime, depth, 0);
            street.sectors = false;
            street.dusk = true;
            street.paint(pixels, depth);
            assertTrue(frames.add(Arrays.hashCode(pixels)));
            assertArrayEquals(daytime, depth, 0);
            for (float d : depth) if (Float.isNaN(d) || d <= 0) throw new AssertionError("invalid projection");
        }
        assertEquals(72, frames.size());
        assertTrue(pair.next());
        assertNotNull(pair.other());
        CampusStreet next = new CampusStreet(a, pair.other(), a, Walls.CLOSED, 0, false);
        assertNull(next.entrance(b));
    }

    @Test
    public void plantersLeaveBothWalkingColumnsClearForEveryPreset() {
        for (CampusStyle style : CampusStyle.values()) {
            CampusLayout layout = new CampusLayout(PLAN, START.preset(style, 0), PAGE, SiteReservations.EMPTY);
            int doors = 0;
            for (Part p : layout.parts) {
                if (p.bay == null || !p.room() || p.height < 3) continue;
                DistrictTapScene room = DistrictTapScene.frontage(p, -1);
                if (room.inward < 0) {
                    assertFalse(
                        CampusAvenue.entrance(p)
                            .pinned());
                    continue;
                }
                doors++;
                for (int cell = 0; cell < 2; cell++) {
                    double x = room.doorX + .5 + (room.alongX ? 0 : cell);
                    double z = room.doorZ + .5 + (room.alongX ? cell : 0);
                    for (Box box : room.boxes) assertPassage(x, z, box);
                    for (Box box : room.panes) assertPassage(x, z, box);
                }
            }
            if (style != CampusStyle.HYBRID) assertTrue(doors > 0);
        }
    }

    private static void assertPassage(double x, double z, Box box) {
        if (box.y0 >= 2.06 || box.y1 <= .06) return;
        assertFalse(x + .3 > box.x0 && x - .3 < box.x1 && z + .3 > box.z0 && z - .3 < box.z1);
    }

    @Test
    public void reglazingRebindsOnlyTheChosenRoomAndCannotChangeAPin() {
        CampusPair pair = pair(false);
        Part owner = pair.anchor;
        CampusFloors before = START.patch(13, owner.bay);
        CampusLayout layout = new CampusLayout(PLAN, before, PAGE, SiteReservations.EMPTY);
        Bay edited = layout.editRoom(pair.other(), Action.GLASS).bay;
        assertTrue(
            edited.room(owner.slot)
                .same(owner.roomData()));
        assertTrue(
            edited.room(pair.other().slot)
                .glass()
                != pair.other()
                    .roomData()
                    .glass());
        CampusFloors next = before.patch(13, edited);
        assertTrue(layout.canEdit(next));
        assertArrayEquals(
            next.encode(),
            CampusFloors.decode(next.encode())
                .encode());
        CampusLayout after = new CampusLayout(PLAN, next, PAGE, SiteReservations.EMPTY);
        for (Part p : after.parts) if (p.bay != null && p.room() && p.bay.id == owner.bay.id && p.slot == owner.slot) {
            CampusPair updated = pair.rebound(after, p);
            assertNotNull(updated);
            assertTrue(
                updated.other()
                    .roomData()
                    .same(edited.room(pair.other().slot)));
            assertTrue(
                updated.anchor.roomData()
                    .same(owner.roomData()));
            assertEquals("pinned", layout.editRoom(pair(true).anchor, Action.GLASS).error);
            return;
        }
        throw new AssertionError("Lost anchor after glazing");
    }

    @Test
    public void windowShowsTheFittingsAndSolidWallHidesThem() {
        DistrictTapScene room = DistrictTapScene.frontage(pair(false).anchor, -1);
        assertFalse(room.panes.isEmpty());
        StreetLens lens = new StreetLens(0);
        lens.at(0, 0);
        Box window = new Box(GalleryScene.GLASS, -1, .75, -3, 1, 2.15, -2.9);
        int[] colors = new int[4];
        for (int i = 0; i < 4; i++) {
            lens.start(pixels, depth, false);
            lens.box(new Box(i % 2 == 0 ? GalleryScene.GOLD : GalleryScene.CYAN, -1, .4, -5, 1, 3, -4), 0, 0, false);
            lens.box(window, 0, 0, i < 2);
            lens.finish();
            colors[i] = pixels[158 * StreetLens.WIDTH + StreetLens.WIDTH / 2];
        }
        assertTrue(colors[0] != colors[1]);
        assertEquals(colors[2], colors[3]);
    }
}
