package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusSection.Walls;
import com.gtie.forge.Survey.Cell;

public final class CampusPanelsTest {

    private static final Pos ORIGIN = new Pos(0, -1, 80, -160);
    private static final CampusPlan PLAN = CampusPlan.start(ORIGIN);
    private static final Survey PAGE = Survey.capture(ORIGIN, ORIGIN, p -> Cell.AIR);
    private static final CampusFloors FLOOR = CampusFloors.EMPTY.edit(0, "Works", 80, 12);

    private static CampusPanels sheet(int id, CampusFloors floors) {
        CampusLayout layout = new CampusLayout(PLAN, floors, PAGE, SiteReservations.EMPTY);
        CampusAvenue avenue = new CampusAvenue(layout);
        assertTrue(avenue.choose(id));
        return new CampusPanels(layout, avenue.current(), -1);
    }

    @Test
    public void bothElevationsPickExactBlockAndSectionOnNegativeAxes() {
        for (int d = 4; d <= 20; d++) for (int j = 0; j < d; j++) {
            int i = CampusFacade.panel(j, d);
            assertTrue(CampusFacade.edge(i, d) <= j && j < CampusFacade.edge(i + 1, d));
        }
        for (int id : new int[] { 30, 31 }) {
            CampusPanels p = sheet(id, FLOOR);
            Part r = p.room;
            assertTrue(p.x < 0 && p.z + r.depth < 0);
            assertFalse(p.pick(190, 80));
            assertFalse(p.pick(6, 120));
            assertEquals(-1, CampusPanels.elevation(r, 98, 4));
            double scale = Math.min(172.0 / r.depth, 108.0 / r.height);
            for (int col = 0; col < r.depth; col++) {
                int j = id == 30 ? r.depth - 1 - col : col;
                int panel = CampusPanels.elevation(r, 98 + (col + .5 - r.depth * .5) * scale, 78);
                for (int k = 1; k < r.height; k++) {
                    assertTrue(p.pick(p.left(col), p.top(k)));
                    assertEquals(j, p.column);
                    assertEquals(k, p.rise);
                    assertEquals(panel, p.selected);
                    assertTrue(p.first[panel] <= j && p.last[panel] >= j);
                }
            }
        }
    }

    @Test
    public void compareTwoPanelsAgainstAllSavedBandsThenRestore() {
        for (int id : new int[] { 30, 31 }) {
            CampusPanels p = sheet(id, FLOOR);
            assertTrue(p.select(0) && p.toggle());
            assertTrue(p.select(2) && p.toggle());
            assertEquals(5, p.mask);
            assertTrue(p.after);
            assertTrue(p.difference() != 0);
            Part peer = p.neighbour(null);
            assertNotNull(peer);
            // One hall across the street from a divided wing. Prefer its adjacent sibling when present.
            assertEquals(31, peer.bay.id);
            assertEquals(id == 30 ? 0 : 1, peer.slot);
            assertNull(p.neighbour(p.room));
            CampusFloors changed = p.proposal(p.layout);
            assertNotNull(changed);
            assertTrue(p.layout.canEdit(changed));
            CampusPlan saved = PLAN.attach(PAGE, "Works", changed);
            NBTTagCompound tag = new NBTTagCompound();
            assertTrue(PLAN.store(tag, saved));
            CampusPlan reopened = CampusPlan.read((NBTTagCompound) tag.copy(), null);
            CampusPanels read = sheet(id, reopened.floors);
            assertTrue(
                peer.roomData()
                    .same(
                        read.neighbour(peer)
                            .roomData()));
            assertEquals(5, read.room.roomData().panes);
            assertEquals(0, p.room.roomData().panes);
            assertEquals(p.glass + p.difference(), read.glass);
            assertEquals(p.solids - p.difference(), read.solids);
            assertEquals(p.lamps, read.lamps);
            int points = 0;
            for (int band = 0; band * CampusFacade.BAND < p.room.height - 1; band++) {
                CampusFacade wall = CampusFacade
                    .select(reopened, PAGE, new CampusFacade.Choice(id, p.room.slot, band, p.material));
                assertNotNull(wall);
                for (CampusFlight.Point pt : wall.points) {
                    assertEquals(p.x, pt.pos.x);
                    assertEquals(pt.target, p.cell(pt.pos.z - p.z, pt.pos.y - p.room.y, 5));
                    points++;
                }
            }
            assertEquals(points, read.glass + read.solids + read.lamps);
            assertTrue(read.select(2) && read.toggle() && read.select(0) && read.toggle());
            org.junit.Assert.assertArrayEquals(
                FLOOR.encode(),
                read.proposal(read.layout)
                    .encode());
        }
    }

    @Test
    public void pinsAndRebuiltLayoutsCannotApplyStagedGlazing() {
        CampusPanels p = sheet(30, FLOOR);
        assertTrue(p.toggle());
        assertNull(p.proposal(sheet(30, FLOOR).layout));
        assertTrue(p.toggle());
        assertNull(p.proposal(p.layout));
        CampusPanels locked = sheet(30, FLOOR.patch(30, p.room.bay.edit(p.room.slot, Action.PIN).bay));
        assertEquals("panePinned", locked.reason(0));
        assertFalse(locked.toggle());
        locked.mask = 1;
        assertNull(locked.proposal(locked.layout));
        assertFalse(locked.select(4));
        assertFalse(locked.select(-1));
    }

    @Test
    public void streetRequiresVisibleFrontAndRejectsNearerSurfaces() {
        int pixels = StreetLens.WIDTH * StreetLens.HEIGHT;
        for (int id : new int[] { 30, 31 }) {
            Part p = sheet(id, FLOOR).room;
            int bearing = id == 30 ? 6 : 2;
            CampusStreet street = new CampusStreet(p, p, p, Walls.CLOSED, bearing, false);
            assertEquals(-1, street.panel(p, 98, 79));
            float[] depth = new float[pixels];
            street.paint(new int[pixels], depth);
            int hits = 0;
            for (int x = 0; x < 196; x++) {
                int section = street.panel(p, x, 79);
                if (section >= 0) hits |= 1 << section;
            }
            assertEquals(15, hits);
            java.util.Arrays.fill(depth, 1f);
            assertEquals(-1, street.panel(p, 98, 79));
            CampusStreet rear = new CampusStreet(p, p, p, Walls.CLOSED, (bearing + 4) % 8, false);
            rear.paint(new int[pixels], depth);
            assertEquals(-1, rear.panel(p, 98, 79));
        }
    }
}
