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

public final class CampusAvenueTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, -1, 80, -64));
    private static final CampusFloors LEVELS = CampusFloors.EMPTY.edit(0, "Main", 80, 5)
        .edit(1, "Upper", 85, 4);

    private static Pos pos(int x, int y, int z) {
        return new Pos(0, PLAN.west + x, y, PLAN.north + z);
    }

    private static Survey at(int x, int y, int z, Cell cell) {
        return Survey.capture(pos(x, y, z), pos(x, y, z), p -> cell);
    }

    private static CampusAvenue avenue(Survey page, CampusFloors floors) {
        return new CampusAvenue(new CampusLayout(PLAN, floors, page, SiteReservations.EMPTY));
    }

    @Test
    public void routeOnlyCreditsMeasuredHeadroomAndStopsAtWorldZero() {
        Survey page = Survey
            .capture(pos(71, 81, 120), pos(73, 82, 135), p -> p.z == 0 && p.y == 82 ? Cell.BLOCK : Cell.AIR);
        CampusAvenue road = avenue(page, LEVELS);
        assertEquals(44, road.missing);
        assertTrue(road.unseen[0]);
        assertFalse(road.unseen[15]);
        assertEquals(128, road.stop);
        assertEquals(0, PLAN.north + road.stop);
        road.move(84);
        assertEquals(1, PLAN.north + road.z);
        road.move(160);
        assertEquals(143, road.z);
        CampusPlan archived = PLAN.attach(page, "Works", LEVELS);
        Survey other = at(30, 81, 11, Cell.AIR);
        CampusAvenue preview = new CampusAvenue(new CampusLayout(archived, LEVELS, other, SiteReservations.EMPTY));
        assertEquals(60, preview.missing);
        assertEquals(-1, preview.stop);
        preview.move(0);
        assertEquals(84, preview.z);
        assertTrue(preview.arch);
    }

    @Test
    public void noWalkThroughLockedColumnsReservationsOrLowFloors() {
        for (Cell cell : new Cell[] { Cell.CABLE, Cell.ACTIVE, Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED }) {
            CampusAvenue road = avenue(at(74, 80, 95, cell), LEVELS);
            assertFalse(road.arch);
            assertEquals(96, road.stop);
            assertEquals(97, road.limit());
            assertEquals(60, road.missing);
        }
        Survey page = Survey.capture(pos(70, 80, 95), pos(77, 81, 102), p -> Cell.AIR);
        SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(page, 0, 0, 0, 8, 8), false);
        CampusAvenue road = new CampusAvenue(new CampusLayout(PLAN, LEVELS, page, sites));
        assertFalse(road.arch);
        assertEquals(102, road.stop);
        CampusFloors low = CampusFloors.EMPTY.edit(0, "Main", 80, 2)
            .edit(1, "Upper", 82, 5);
        assertEquals(143, avenue(page, low).stop);
        assertEquals(143, avenue(page, CampusFloors.EMPTY.edit(0, "Roof", 254, 2)).limit());
        assertFalse(avenue(page, low).arch);
    }

    @Test
    public void facadeSectionDoesNotMoveTheOtherRoomOrDoorsOnSave() {
        Survey page = at(3, 81, 4, Cell.AIR);
        CampusAvenue road = avenue(page, LEVELS);
        Part original = road.current();
        assertEquals(30, original.bay.id);
        assertEquals(68, CampusAvenue.wall(original));
        assertTrue(road.choose(31));
        Part right = road.current();
        assertEquals(76, CampusAvenue.wall(right));
        assertEquals(0, right.slot);
        Bay pinned = right.bay.edit(right.slot, Action.PIN).bay;
        CampusFloors first = LEVELS.patch(31, pinned);
        assertEquals("pinned", pinned.window(right.slot, 1).error);
        CampusPlan baseline = PLAN.attach(page, "Works", first);
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(PLAN.store(owner, baseline));
        for (int i = 0; i < 4; i++) {
            Bay west = original.bay.window(0, i).bay;
            assertTrue(original.bay.same(west.window(0, i).bay));
            for (int j = 0; j < 4; j++) assertEquals(
                i == j,
                west.room(0)
                    .glass(j));
            assertTrue(
                west.room(0)
                    .glass(i));
            assertEquals(1 << i, west.edit(0, Action.MIRROR).bay.room(0).panes);
        }
        Bay edited = original.bay.window(0, 1).bay.edit(0, Action.PIN).bay;
        if (!edited.room(0)
            .alongX()) edited = edited.edit(0, Action.REROUTE).bay;
        CampusFloors next = first.patch(30, edited);
        assertTrue(CampusLayout.allowed(baseline, page, SiteReservations.EMPTY, next));
        assertTrue(baseline.store(owner, baseline.attach(page, "Works", next)));
        assertFalse(baseline.store(owner, baseline.attach(page, "Works", first)));
        CampusPlan loaded = CampusPlan.read((NBTTagCompound) owner.copy(), null);
        assertTrue(pinned.same(loaded.floors.rooms.find(31)));
        assertTrue(edited.same(loaded.floors.rooms.find(30)));
        CampusAvenue reopened = avenue(page, loaded.floors);
        assertEquals(133, CampusAvenue.door(reopened.current()));
        assertEquals(
            2,
            reopened.current()
                .roomData().panes);
        assertTrue(reopened.choose(31));
        assertEquals(133, CampusAvenue.door(reopened.current()));
        assertFalse(
            reopened.current()
                .roomData()
                .glass(1));
        Survey protectedWest = at(63, 80, 132, Cell.ACTIVE);
        assertFalse(CampusLayout.allowed(baseline, protectedWest, SiteReservations.EMPTY, next));
        assertFalse(avenue(protectedWest, next).choose(30));
    }

    @Test
    public void connectedTwoWideStairsWithClearHeadroomAtEveryRise() {
        for (int rise = 3; rise <= 16; rise++) {
            CampusFloors levels = CampusFloors.EMPTY.edit(0, "Ground", 80, rise)
                .edit(1, "Roof", 80 + rise, 3);
            CampusAvenue road = avenue(at(10, 80, 10, Cell.AIR), levels);
            assertTrue(road.climb());
            assertEquals(84, road.z);
            for (boolean east : new boolean[] { false, true }) {
                CampusStair s = east ? new CampusStair(road.layout, true) : road.stairs;
                assertEquals(rise, s.rise);
                assertEquals(-1, s.obstacle);
                assertEquals(s.path.size(), s.unknown);
                assertTrue(s.path.size() <= 61);
                assertEquals(72, s.current().part.x);
                assertEquals(80, s.current().part.y);
                for (int i = 1; i <= s.end(); i++) {
                    Part prev = s.current().part;
                    assertTrue(s.advance(1, false));
                    Part now = s.current().part;
                    assertTrue(now.y >= prev.y && now.y - prev.y <= 1);
                    int overlapX = Math.min(prev.x + prev.width, now.x + now.width) - Math.max(prev.x, now.x);
                    int overlapZ = Math.min(prev.z + prev.depth, now.z + now.depth) - Math.max(prev.z, now.z);
                    assertTrue(overlapX == 0 && overlapZ == 2 || overlapX == 2 && overlapZ == 0);
                    for (int j = 0; j < i; j++) {
                        Part earlier = s.path.get(j).part;
                        if (now.meets(earlier.x, earlier.z, earlier.width, earlier.depth))
                            assertTrue(now.y - earlier.y >= 3);
                    }
                }
                assertEquals(72, s.current().part.x);
                assertEquals(80 + rise, s.current().part.y);
                assertFalse(s.advance(1, false));
                while (s.advance(-1, true)) assertTrue(s.index == 0 || s.current().landing);
                assertEquals(0, s.index);
            }
            road.move(143);
            assertNull(road.stairs);
        }
    }

    @Test
    public void climbCannotSkipAnObstacleAndCanCompareTheOtherCore() {
        CampusAvenue road = avenue(at(51, 80, 90, Cell.ACTIVE), LEVELS);
        road.climb();
        CampusStair left = road.stairs;
        assertTrue(left.closed);
        while (left.advance(1, true)) assertTrue(left.index < left.obstacle);
        assertEquals(17, left.obstacle);
        assertEquals(16, left.index);
        assertFalse(left.advance(1, false));
        CampusStair right = new CampusStair(road.layout, true);
        assertEquals(-1, right.obstacle);
        assertTrue(right.advance(1, true));
        assertEquals(87, right.current().part.x);
        road = avenue(at(72, 81, 92, Cell.BLOCK), LEVELS);
        road.climb();
        assertNull(road.stairs);
        assertEquals(93, road.z);
        road = avenue(at(56, 82, 87, Cell.BLOCK), LEVELS);
        road.climb();
        assertEquals(17, road.stairs.obstacle);
        CampusFloors ground = CampusFloors.EMPTY.edit(0, "One", 80, 3);
        for (CampusFloors levels : new CampusFloors[] { ground, ground.edit(1, "Far", 97, 4) }) {
            CampusStair gap = new CampusStair(avenue(at(5, 80, 5, Cell.AIR), levels).layout, false);
            assertNull(gap.current());
            assertFalse(gap.advance(1, true));
        }
        CampusFloors low = ground.edit(1, "Two", 86, 2)
            .edit(2, "Low", 88, 2);
        CampusStair s = new CampusStair(avenue(at(5, 80, 5, Cell.AIR), low).layout, false);
        assertTrue(s.obstacle > 0);
        assertEquals(86, s.path.get(s.obstacle).part.y);
    }

    @Test
    public void bothEntrancesConnectAndDoNotBypassADisplacedDoorOrAClosedStreet() {
        Survey empty = at(20, 80, 40, Cell.AIR);
        CampusAvenue road = avenue(empty, LEVELS);
        assertFalse(road.enter());
        Bay west = road.pin().bay;
        assertEquals(9, west.room(0).access);
        assertTrue(road.choose(31));
        Bay east = road.pin().bay;
        assertEquals(9, east.room(0).access);
        CampusFloors saved = LEVELS.patch(30, west)
            .patch(31, east);
        CampusAvenue both = avenue(empty, saved);
        for (int id : new int[] { 30, 31 }) {
            assertTrue(both.choose(id));
            assertTrue(both.enter());
            assertEquals(132, both.z);
            assertEquals(id, both.interior.selected.bay.id);
            assertEquals(1, both.interior.visible.size());
            assertEquals(id == 30 ? 18 : 17, both.entryLength);
            assertEquals(both.entryLength, both.unverified);
            both.move(143);
            assertNull(both.interior);
        }
        Survey page = Survey.capture(
            pos(67, 81, 132),
            pos(76, 82, 143),
            p -> p.x == PLAN.west + 69 && p.z == PLAN.north + 132 ? Cell.BLOCK : Cell.AIR);
        CampusAvenue blocked = avenue(page, saved);
        assertFalse(blocked.enter());
        assertNull(blocked.interior);
        assertTrue(blocked.choose(31));
        assertTrue(blocked.enter());
        assertEquals(0, blocked.unverified);
        CampusAvenue adjusted = avenue(page, LEVELS);
        Bay shifted = adjusted.pin().bay;
        assertEquals(10, shifted.room(0).access);
        assertTrue(avenue(page, LEVELS.patch(30, shifted)).enter());
        CampusAvenue cut = avenue(at(72, 81, 141, Cell.BLOCK), saved);
        assertFalse(cut.enter());
        assertEquals(142, cut.z);
        assertEquals("path", avenue(empty, CampusFloors.EMPTY.edit(0, "Low", 80, 2)).pin().error);
    }

    @Test
    public void noHiddenWallEditsAndNoLargerPacket() {
        Survey page = at(11, 80, 12, Cell.AIR);
        CampusAvenue road = avenue(page, LEVELS);
        for (int i = 0; i < 8; i++) {
            assertEquals(i < 4 ? 30 : 31, road.current().bay.id);
            assertEquals(i % 4, road.section);
            assertEquals(0, road.current().slot);
            road.next(1);
        }
        road.next(-1);
        assertEquals(31, road.current().bay.id);
        road.closeUp = true;
        CampusAvenue rebuilt = avenue(page, LEVELS);
        rebuilt.restore(road);
        assertTrue(rebuilt.closeUp);
        assertEquals(3, rebuilt.section);
        Bay original = CampusRooms.layout(LEVELS, 30);
        assertEquals("edge", original.window(0, 4).error);
        assertEquals(
            "edge",
            CampusRooms.layout(LEVELS, 0)
                .window(0, 1).error);
        byte[] old = LEVELS.patch(30, original)
            .encode();
        assertArrayEquals(
            old,
            CampusFloors.decode(old)
                .encode());
        Bay modified = original;
        for (int i = 0; i < 4; i++) modified = modified.window(0, i).bay;
        byte[] data = LEVELS.patch(30, modified)
            .encode();
        assertEquals(old.length, data.length);
        assertArrayEquals(
            data,
            CampusFloors.decode(data)
                .encode());
        assertEquals(64, old[4] ^ data[4]);
        assertEquals(120, old[9] ^ data[9]);
        byte[] noFlag = data.clone();
        noFlag[4] = old[4];
        assertNull(CampusFloors.decode(noFlag));
        byte[] empty = old.clone();
        empty[4] = data[4];
        assertNull(CampusFloors.decode(empty));
        byte[] wrongArea = data.clone();
        wrongArea[3] = 0;
        assertNull(CampusFloors.decode(wrongArea));
        byte[] unused = data.clone();
        unused[9] |= 128;
        assertNull(CampusFloors.decode(unused));
        for (int n = 0; n < data.length; n++) assertNull(CampusFloors.decode(Arrays.copyOf(data, n)));
        assertNotNull(CampusFloors.decode(data));
    }

    @Test
    public void splitOneUnpinnedHallKeepsBothFinishesAndClearsBothApproachesOrNeither() {
        Survey page = at(3, 81, 4, Cell.AIR);
        Bay west = CampusRooms.layout(LEVELS, 30)
            .edit(0, Action.LIGHT).bay.window(0, 1).bay;
        CampusFloors levels = LEVELS.patch(30, west);
        CampusAvenue road = avenue(page, levels);
        assertTrue(road.choose(30));
        assertTrue(road.canDivide());
        Bay split = road.divide().bay;
        assertNotNull(split);
        assertEquals(2, split.size());
        assertEquals(2, split.room(1).z - split.room(0).z - split.room(0).d);
        for (int i = 0; i < 2; i++) {
            assertEquals(18, split.room(i).w);
            assertEquals(8, split.room(i).d);
            assertEquals(4 + 10 * i, split.room(i).access);
            assertEquals(west.room(0).finish, split.room(i).finish);
            assertEquals(2, split.room(i).panes);
            CampusAvenue obstructed = avenue(at(70, 81, 127 + 10 * i, Cell.BLOCK), levels);
            assertEquals("blockedDoor", obstructed.divide().error);
        }
        CampusFloors next = levels.patch(30, split);
        assertTrue(road.layout.canEdit(next));
        assertTrue(avenue(page, next).layout.canEdit(levels));
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(PLAN.store(owner, PLAN.attach(page, "Mill", next)));
        assertTrue(split.same(CampusPlan.read(owner, null).floors.rooms.find(30)));
        assertFalse(avenue(page, next).canDivide());
        CampusAvenue pinned = avenue(page, levels.patch(30, road.pin().bay));
        assertFalse(pinned.canDivide());
        assertEquals("pinned", pinned.divide().error);
    }

    @Test
    public void bothShopsTurnTogetherIntoTheStreetWithoutLosingFinishesOrTouchingAPin() {
        Survey page = at(3, 81, 4, Cell.AIR);
        Bay west = CampusRooms.layout(LEVELS, 30)
            .edit(0, Action.PIN).bay;
        Bay east = CampusRooms.layout(LEVELS, 31)
            .window(1, 2).bay.edit(0, Action.LIGHT).bay;
        CampusFloors before = LEVELS.patch(30, west)
            .patch(31, east);
        CampusAvenue road = avenue(page, before);
        assertTrue(road.choose(31));
        assertTrue(road.canFaceBoth());
        Bay both = road.faceBoth().bay;
        assertNotNull(both);
        assertEquals(4, both.room(0).access);
        assertEquals(14, both.room(1).access);
        assertEquals(east.room(0).finish, both.room(0).finish);
        assertEquals(4, both.room(1).panes);
        for (int slot = 0; slot < 2; slot++) {
            assertEquals(18, both.room(slot).w);
            assertEquals(8, both.room(slot).d);
            assertEquals(1, both.room(slot).pose);
        }
        CampusFloors next = before.patch(31, both);
        assertTrue(road.layout.canEdit(next));
        assertTrue(avenue(page, next).layout.canEdit(before));
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(PLAN.store(data, PLAN.attach(page, "Mill", next)));
        CampusFloors loaded = CampusPlan.read(data, null).floors;
        assertTrue(west.same(loaded.rooms.find(30)));
        assertTrue(both.same(loaded.rooms.find(31)));
        CampusAvenue saved = avenue(page, loaded);
        assertTrue(saved.choose(31));
        assertFalse(saved.canFaceBoth());
        assertEquals("pinned", saved.faceBoth().error);
        for (int z : new int[] { 127, 137 }) {
            CampusAvenue blocked = avenue(at(73, 81, z, Cell.BLOCK), before);
            assertTrue(blocked.choose(31));
            assertEquals("blockedDoor", blocked.faceBoth().error);
        }
    }
}
