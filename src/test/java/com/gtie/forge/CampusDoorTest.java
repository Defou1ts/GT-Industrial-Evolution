package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.Survey.Cell;

public final class CampusDoorTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, 8, 80, 8));
    private static final CampusFloors START = CampusFloors.EMPTY.edit(0, "Works", 80, 7)
        .style(3, CampusStyle.ATRIUM);
    private static final Survey PAGE = Survey.capture(new Pos(0, 6, 80, 6), new Pos(0, 9, 82, 9), p -> Cell.ACTIVE);

    private static CampusFloors decorated() {
        Bay b = CampusRooms.generated(START, 12)
            .trim(0, 6, false).bay.trim(1, 1, false).bay.edit(0, Action.INTERIOR).bay;
        return START.patch(12, b);
    }

    private static CampusPair pair(CampusFloors floors) {
        CampusLayout layout = new CampusLayout(PLAN, floors, PAGE, SiteReservations.EMPTY);
        for (Part p : layout.parts)
            if (p.room() && p.bay != null && p.bay.id == 12 && p.slot == 0) return new CampusPair(layout, p);
        throw new AssertionError("missing anchor");
    }

    @Test
    public void pinEveryAutomaticDoorWithoutChangingItsNeighbourOrLosingTheOriginalBytes() {
        for (CampusStyle style : CampusStyle.values()) if (style != CampusStyle.HYBRID) {
            CampusFloors levels = START.style(3, style);
            for (CampusFloors f : new CampusFloors[] { levels, levels.swap(3) }) for (int id = 12; id < 16; id++) {
                Bay b = CampusRooms.generated(f, id);
                byte[] before = f.patch(id, b)
                    .encode();
                for (int slot = 0; slot < b.size(); slot++) {
                    Bay pin = b.edit(slot, Action.PIN).bay;
                    assertNotNull(pin);
                    assertTrue(pin.valid(f));
                    assertSame(style, pin.template);
                    for (int i = 0; i < b.size(); i++) {
                        assertEquals(
                            i == slot,
                            pin.room(i)
                                .pinned());
                        assertTrue(
                            b.entrance(i)
                                .same(pin.entrance(i)));
                        assertEquals(b.interior(i), pin.interior(i));
                    }
                    byte[] data = f.patch(id, pin)
                        .encode();
                    assertEquals(before.length, data.length);
                    Bay read = CampusRooms.layout(CampusFloors.decode(data), id);
                    assertTrue(pin.same(read));
                    assertArrayEquals(
                        before,
                        f.patch(id, read.edit(slot, Action.PIN).bay)
                            .encode());
                }
            }
        }
    }

    @Test
    public void pairedEditIsAtomicAcrossParcelsAndKeepsAShiftedDoor() {
        CampusFloors original = decorated();
        CampusPair rooms = pair(original);
        byte[] before = original.encode();
        assertTrue(rooms.canPin());
        CampusFloors both = rooms.pin(original);
        assertTrue(new CampusLayout(PLAN, original, PAGE, SiteReservations.EMPTY).canEdit(both));
        assertFalse(pair(both).canPin());
        assertArrayEquals(new int[] { 13, 36, 3 }, pair(both).schedule().total);
        Bay first = rooms.anchor.bay.edit(0, Action.PIN).bay.edit(0, Action.DOOR_PLUS).bay;
        CampusFloors one = original.patch(12, first);
        assertArrayEquals(new int[] { 16, 36 }, pair(one).schedule().rooms);
        assertNull(rooms.pin(one));
        CampusFloors locked = pair(one).pin(one);
        assertTrue(
            first.room(0)
                .same(pair(locked).anchor.roomData()));
        assertTrue(
            pair(locked).other()
                .roomData()
                .pinned());
        assertTrue(rooms.next());
        int id = rooms.other().bay.id;
        assertTrue(id != 12);
        CampusFloors street = rooms.pin(original);
        assertTrue(
            CampusRooms.layout(street, id)
                .room(rooms.other().slot)
                .pinned());
        assertTrue(
            CampusRooms.layout(street, 12)
                .room(0)
                .pinned());
        assertArrayEquals(before, original.encode());
    }

    @Test
    public void slideByOneStopAtBothEndsAndRecheckTheNewApproach() {
        CampusFloors f = decorated();
        for (int slot = 0; slot < 2; slot++) {
            Bay b = CampusRooms.layout(f, 12)
                .edit(slot, Action.PIN).bay;
            assertEquals("guard", b.edit(slot, Action.DOOR_PLUS, candidate -> false).error);
            Bay shifted = b.edit(slot, Action.DOOR_PLUS).bay;
            Part p = b.part(f, slot, true), s = shifted.part(f, slot, true);
            assertEquals(p.x + (slot == 0 ? 1 : 0), s.x);
            assertEquals(p.z + (slot == 1 ? 1 : 0), s.z);
            assertTrue(b.same(shifted.edit(slot, Action.DOOR_MINUS).bay));
            for (Action direction : new Action[] { Action.DOOR_PLUS, Action.DOOR_MINUS }) {
                Bay last = b;
                for (int i = 0; i < 20; i++) {
                    CampusRooms.Change next = last.edit(slot, direction);
                    if (next.error != null) break;
                    last = next.bay;
                    assertTrue(last.valid(f));
                }
                assertEquals("doorEdge", last.edit(slot, direction).error);
            }
            CampusFloors previous = f.patch(12, b), next = f.patch(12, shifted);
            CampusPlan saved = PLAN.attach(PAGE, "Works", previous);
            assertTrue(CampusLayout.allowed(saved, PAGE, SiteReservations.EMPTY, next));
            Pos corner = new Pos(0, PLAN.west + s.x + s.width - 1, 80, PLAN.north + s.z + s.depth - 1);
            for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.ACTIVE, Cell.UNKNOWN }) {
                Survey blocked = Survey.capture(corner, new Pos(0, corner.x + 1, 81, corner.z + 1), pos -> cell);
                assertFalse(CampusLayout.allowed(saved, blocked, SiteReservations.EMPTY, next));
            }
        }
    }

    @Test
    public void mixedPinRequiresItsMarkerAndExactTemplateAndSurvivesReopen() {
        CampusFloors floors = decorated();
        CampusFloors locked = floors.patch(
            12,
            CampusRooms.layout(floors, 12)
                .edit(0, Action.PIN).bay);
        byte[] before = floors.encode(), after = locked.encode();
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(PLAN.store(data, PLAN.attach(PAGE, "Works", locked)));
        CampusPlan saved = CampusPlan.read(data, null);
        assertArrayEquals(after, saved.floors.encode());
        assertArrayEquals(new int[] { 13, 36, 3 }, pair(saved.floors).schedule().total);
        int changes = 0;
        for (int i = 0; i < before.length; i++) if (before[i] != after[i]) {
            byte[] forged = after.clone();
            forged[i] = before[i];
            assertNull(CampusFloors.decode(forged));
            if (changes == 0) {
                assertEquals(0x40, before[i] ^ after[i]);
                forged = after.clone();
                forged[i + 3]++;
                assertNull(CampusFloors.decode(forged));
            }
            changes++;
        }
        assertEquals(2, changes);
    }
}
