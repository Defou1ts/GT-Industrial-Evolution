package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.CopyDoor;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.Survey.Cell;

public final class CampusCopyTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, 8, 80, 8));
    private static final Survey PAGE = Survey.capture(new Pos(0, 6, 80, 6), new Pos(0, 9, 82, 9), p -> Cell.ACTIVE);
    private static final CampusFloors START = CampusFloors.EMPTY.edit(0, "Works", 80, 7)
        .style(3, CampusStyle.ATRIUM);

    private static CampusFloors pair() {
        Bay b = CampusRooms.generated(START, 12)
            .trim(0, 6, false).bay.edit(0, Action.INTERIOR).bay.edit(1, Action.PIN).bay;
        return START.patch(12, b);
    }

    private static CampusCopy preview(CampusFloors levels, Survey survey, SiteReservations sites) {
        CampusLayout view = new CampusLayout(PLAN, levels, survey, sites);
        for (Part room : view.parts) if (room.room() && room.bay != null && room.bay.id == 12 && room.slot == 0)
            return new CampusCopy(view, room);
        throw new AssertionError("source hidden");
    }

    @Test
    public void selectableCentersKeepBothEntrancesAndNeverTouchDraft() {
        CampusFloors initial = pair();
        byte[] before = initial.encode();
        CampusCopy copy = preview(initial, PAGE, SiteReservations.EMPTY);
        assertEquals(16, copy.count());
        assertTrue(copy.layout.editRoom(copy.source, Action.COPY).bay.same(copy.target.bay));
        assertEquals("X -54 … -47", copy.bounds(true));
        assertEquals("Z -4 … 3", copy.bounds(false));
        assertEquals("A4–B5", copy.sectors());
        Set<Integer> seen = new HashSet<>();
        Bay old = copy.source.bay;
        for (int i = 0; i < copy.count(); i++) {
            Room r = copy.option(i);
            copy.nearest(r.x + 4, r.z + 4);
            assertEquals(i, copy.index());
            assertTrue(seen.add(r.z * 20 + r.x));
            assertTrue(copy.missing >= 8 * 8 * 7);
            assertEquals(0, copy.solid);
            assertNotNull(copy.proposal);
            Bay b = copy.proposal.rooms.find(12);
            assertEquals(3, b.size());
            for (int slot = 0; slot < 2; slot++) {
                assertTrue(
                    b.entrance(slot)
                        .same(old.entrance(slot)));
                assertTrue(
                    b.room(slot)
                        .same(old.room(slot)));
            }
            assertTrue(
                b.room(1)
                    .pinned());
            assertFalse(
                b.room(2)
                    .pinned());
            assertTrue(
                b.entrance(2)
                    .pinned());
            assertEquals(6, b.room(2).trim);
            assertEquals(CampusStyle.BOULEVARD, b.interior(2));
            assertEquals(CampusStyle.ATRIUM, b.interior(1));
            assertEquals(36, new CampusTrim(b.part(initial, 1, false)).count[CampusTrim.ALL]);
        }
        copy.step(1);
        assertEquals(0, copy.index());
        copy.step(-1);
        assertEquals(copy.count() - 1, copy.index());
        assertArrayEquals(before, copy.layout.floors.encode());
    }

    @Test
    public void compareBothRoutesThenSaveAndColdReadOneCopy() {
        CampusFloors initial = pair();
        CampusCopy copy = preview(initial, PAGE, SiteReservations.EMPTY);
        copy.nearest(16, 16);
        assertEquals("X -51 … -44", copy.bounds(true));
        assertEquals("Z -3 … 4", copy.bounds(false));
        byte[] auto = copy.proposal.encode();
        copy.cycleDoor();
        assertEquals(CopyDoor.X, copy.door);
        assertEquals(16, copy.target.roomData().access);
        assertEquals(1, copy.lane.width);
        copy.cycleDoor();
        assertEquals(CopyDoor.Z, copy.door);
        assertEquals(36, copy.target.roomData().access);
        assertEquals(1, copy.lane.depth);
        CampusPlan previous = PLAN.attach(PAGE, "Works", initial);
        assertTrue(CampusLayout.allowed(previous, PAGE, SiteReservations.EMPTY, copy.proposal));
        NBTTagCompound root = new NBTTagCompound();
        assertTrue(PLAN.store(root, previous));
        CampusPlan saved = previous.attach(PAGE, "Works", copy.proposal);
        assertTrue(previous.store(root, saved));
        assertFalse(previous.store(root, saved));
        CampusPlan read = CampusPlan.read(root, null);
        assertArrayEquals(copy.proposal.encode(), read.floors.encode());
        assertEquals(
            36,
            read.floors.rooms.find(12)
                .room(2).access);
        assertEquals(initial.encode().length + 7, copy.proposal.encode().length);
        copy.cycleDoor();
        assertArrayEquals(auto, copy.proposal.encode());
        copy.turn();
        assertEquals(1, copy.target.roomData().pose);
        for (int i = 0; i < 3; i++) copy.turn();
        assertArrayEquals(auto, copy.proposal.encode());
    }

    @Test
    public void blockedDestinationAndEitherApproachAreRechecked() {
        CampusFloors initial = pair();
        CampusPlan saved = PLAN.attach(PAGE, "Works", initial);
        CampusCopy copy = preview(initial, PAGE, SiteReservations.EMPTY);
        for (int route = 0; route < 3; route++) {
            copy.nearest(14, 14);
            for (Part p : new Part[] { copy.target, copy.lane }) {
                Pos at = new Pos(0, PLAN.west + p.x + p.width - 1, 80, PLAN.north + p.z + p.depth - 1);
                for (Cell cell : new Cell[] { Cell.ACTIVE, Cell.CABLE, Cell.PRIVATE, Cell.UNKNOWN }) {
                    Survey obstacle = Survey.capture(at, at, pos -> cell);
                    assertFalse(CampusLayout.allowed(saved, obstacle, SiteReservations.EMPTY, copy.proposal));
                    CampusCopy choices = preview(initial, obstacle, SiteReservations.EMPTY);
                    for (int j = 0; j < route; j++) choices.cycleDoor();
                    for (int j = 0; j < choices.count(); j++) assertFalse(
                        choices.option(j)
                            .same(copy.target.roomData()));
                }
                Survey site = Survey.capture(at, new Pos(0, at.x + 7, 80, at.z + 7), pos -> Cell.AIR);
                SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(site, 0, 0, 0, 8, 8), false);
                assertFalse(CampusLayout.allowed(saved, PAGE, sites, copy.proposal));
            }
            copy.cycleDoor();
        }
    }

    @Test
    public void rotateRectangularCopyAndRecoverFromNoSpace() {
        Bay manual = new Bay(12, false, new Room(0, 0, 12, 7, 0, 0, 5), new Room(0, 8, 12, 12, 0, 0));
        CampusFloors original = START.patch(12, manual);
        CampusCopy copy = preview(original, PAGE, SiteReservations.EMPTY);
        assertEquals(0, copy.count());
        assertNull(copy.proposal);
        assertEquals("copySpace", copy.error);
        copy.step(1);
        copy.turn();
        assertNotNull(copy.proposal);
        assertEquals(7, copy.target.width);
        assertEquals(12, copy.target.depth);
        assertNull(copy.lane);
        copy.cycleDoor();
        assertNotNull(copy.lane);
        assertTrue(
            copy.target.roomData()
                .pinned());
        assertTrue(
            copy.target.bay.room(0)
                .same(manual.room(0)));
        copy.turn();
        assertNull(copy.target);
        assertNull(copy.proposal);
        assertArrayEquals(original.encode(), copy.layout.floors.encode());
    }

    @Test
    public void capacityStopsBeforeAnotherCopy() {
        Bay full = new Bay(
            12,
            false,
            new Room(0, 0, 4, 4, 0, 0),
            new Room(6, 0, 4, 4, 0, 0),
            new Room(12, 0, 4, 4, 0, 0),
            new Room(0, 6, 4, 4, 0, 0));
        CampusCopy copy = preview(START.patch(12, full), PAGE, SiteReservations.EMPTY);
        assertEquals("full", copy.error);
        assertNull(copy.proposal);
        assertEquals(0, copy.count());
    }
}
