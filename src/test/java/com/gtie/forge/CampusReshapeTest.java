package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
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
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.Change;
import com.gtie.forge.Survey.Cell;

public final class CampusReshapeTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, 8, 80, 8));
    private static final Survey PAGE = Survey.capture(new Pos(0, 6, 80, 6), new Pos(0, 9, 82, 9), p -> Cell.ACTIVE);
    private static final CampusFloors START = CampusFloors.EMPTY.edit(0, "Works", 80, 7)
        .style(3, CampusStyle.ATRIUM);

    private static CampusFloors rooms(boolean locked) {
        Bay bay = CampusRooms.generated(START, 12)
            .trim(0, 6, false).bay.trim(1, 1, false).bay.edit(0, Action.INTERIOR).bay;
        return START.patch(12, locked ? bay.edit(1, Action.PIN).bay : bay);
    }

    private static CampusLayout view(CampusFloors floors) {
        return new CampusLayout(PLAN, floors, PAGE, SiteReservations.EMPTY);
    }

    private static Part room(CampusLayout view, int slot) {
        for (Part p : view.parts) if (p.room() && p.bay != null && p.bay.id == 12 && p.slot == slot) return p;
        throw new AssertionError("missing room");
    }

    private static CampusFloors edit(CampusFloors input, int slot, Action action) {
        CampusLayout layout = view(input);
        Change change = layout.editRoom(room(layout, slot), action);
        assertNull(change.error);
        CampusFloors next = input.patch(12, change.bay);
        assertTrue(layout.canEdit(next));
        return next;
    }

    @Test
    public void moveAcrossNegativeSeamAndReopenKeepingAutomaticOrPinnedPeer() {
        for (boolean pinned : new boolean[] { false, true }) {
            CampusFloors original = rooms(pinned);
            CampusLayout before = view(original);
            CampusPair pair = new CampusPair(before, room(before, 0));
            assertEquals(-4, PLAN.north + pair.anchor.z);
            assertEquals(3, PLAN.north + pair.anchor.z + pair.anchor.depth - 1);
            CampusFloors east = edit(original, 0, Action.EAST);
            CampusPlan plan = PLAN.attach(PAGE, "Works", original);
            assertTrue(CampusLayout.allowed(plan, PAGE, SiteReservations.EMPTY, east));
            NBTTagCompound data = new NBTTagCompound();
            assertTrue(PLAN.store(data, plan));
            CampusPlan saved = plan.attach(PAGE, "Works", east);
            assertTrue(plan.store(data, saved));
            assertFalse(plan.store(data, saved));
            CampusFloors read = CampusPlan.read(data, null).floors;
            assertArrayEquals(east.encode(), read.encode());
            CampusLayout after = view(read);
            CampusPair next = pair.rebound(after, room(after, 0));
            assertEquals(pair.anchor.x + 1, next.anchor.x);
            assertEquals(26, CampusAvenue.entrance(next.anchor).access);
            assertEquals(CampusStyle.BOULEVARD, next.anchor.bay.interior(0));
            assertEquals(CampusStyle.ATRIUM, next.other().bay.interior(1));
            assertTrue(
                next.other()
                    .roomData()
                    .same(
                        pair.other()
                            .roomData()));
            assertEquals(
                pinned,
                next.other()
                    .roomData()
                    .pinned());
            assertTrue(
                CampusAvenue.entrance(next.other())
                    .same(CampusAvenue.entrance(pair.other())));
            assertArrayEquals(new int[] { 13, 36, 3 }, next.schedule().total);
            assertArrayEquals(original.encode(), edit(read, 0, Action.RESTORE).encode());
            assertArrayEquals(original.encode(), edit(read, 0, Action.WEST).encode());
            assertNull(pair.rebound(after, room(after, 1)));
        }
    }

    @Test
    public void restoreOnlyOneShapeIncludingPoseAfterChangingBothRoomsAndTheirFinishes() {
        CampusFloors after = edit(rooms(false), 0, Action.TURN);
        for (Action action : new Action[] { Action.MIRROR, Action.NARROW, Action.LENGTHEN, Action.EAST, Action.LIGHT })
            after = edit(after, 0, action);
        after = edit(after, 1, Action.NORTH);
        Bay both = after.rooms.find(12);
        assertTrue(both.canRestore(0));
        assertTrue(both.canRestore(1));
        CampusFloors restored = edit(CampusFloors.decode(after.encode()), 0, Action.RESTORE);
        Bay shape = restored.rooms.find(12);
        assertFalse(shape.canRestore(0));
        assertTrue(shape.canRestore(1));
        assertTrue(
            both.room(1)
                .same(shape.room(1)));
        assertTrue(
            shape.room(0)
                .sameShape(
                    CampusRooms.generated(START, 12)
                        .room(0)));
        assertEquals(both.room(0).finish, shape.room(0).finish);
        assertEquals(6, shape.room(0).trim);
        assertTrue(shape.same(CampusFloors.decode(restored.encode()).rooms.find(12)));
    }

    @Test
    public void taggedShapesMustMatchExactChangedSlotsAndStayClear() {
        CampusFloors original = rooms(true);
        byte[] old = original.encode();
        byte[] bytes = edit(original, 0, Action.EAST).encode();
        assertEquals(old.length, bytes.length);
        int tag = 0;
        while (old[tag] == bytes[tag]) tag++;
        assertEquals(0x22, old[tag] ^ bytes[tag]);
        for (int flip : new int[] { 2, 4, 6, 8, 16, 32, 34, 64, 128 }) {
            byte[] corrupt = bytes.clone();
            corrupt[tag] ^= flip;
            assertNull(CampusFloors.decode(corrupt));
        }
        for (int z : new int[] { 1, 14, 255 }) {
            byte[] corrupt = bytes.clone();
            corrupt[tag + 4] = (byte) z;
            assertNull(CampusFloors.decode(corrupt));
        }
        byte[] forged = bytes.clone();
        forged[tag] |= 4;
        forged[tag + 11] = 0;
        CampusFloors shifted = CampusFloors.decode(forged);
        assertNotNull(shifted);
        assertFalse(CampusLayout.allowed(PLAN.attach(PAGE, "Works", original), PAGE, SiteReservations.EMPTY, shifted));
    }

    @Test
    public void movedApproachRespectsVisibilityLineAndReservations() {
        CampusFloors original = rooms(false), moved = edit(original, 0, Action.EAST);
        CampusPlan plan = PLAN.attach(PAGE, "Works", original);
        Part lane = moved.rooms.find(12)
            .part(moved, 0, true);
        Pos pos = new Pos(0, PLAN.west + lane.x + lane.width - 1, 80, PLAN.north + lane.z + lane.depth - 1);
        for (Cell c : new Cell[] { Cell.ACTIVE, Cell.CABLE, Cell.PRIVATE, Cell.UNKNOWN }) {
            Survey blocked = Survey.capture(pos, pos, p -> c);
            assertFalse(CampusLayout.allowed(plan, blocked, SiteReservations.EMPTY, moved));
            assertFalse(new CampusLayout(plan, original, blocked, SiteReservations.EMPTY).canEdit(moved));
        }
        Survey site = Survey.capture(pos, new Pos(0, pos.x + 7, 80, pos.z + 7), p -> Cell.AIR);
        SiteReservations locked = SiteReservations.EMPTY.with(PlatformDraft.local(site, 0, 0, 0, 8, 8), false);
        assertFalse(CampusLayout.allowed(plan, PAGE, locked, moved));
        assertFalse(new CampusLayout(plan, original, PAGE, locked).canEdit(moved));
    }

    @Test
    public void generatedCopiesKeepAutomaticAccessAndOriginalsCannotBeDeleted() {
        CampusFloors first = rooms(true);
        CampusFloors copy = edit(first, 0, Action.COPY);
        Bay bay = CampusFloors.decode(copy.encode()).rooms.find(12);
        assertEquals(3, bay.size());
        assertTrue(
            bay.entrance(2)
                .pinned());
        assertFalse(bay.canRestore(2));
        assertEquals(6, bay.room(2).trim);
        assertEquals(CampusStyle.BOULEVARD, bay.interior(2));
        assertTrue(
            bay.entrance(1)
                .same(
                    first.rooms.find(12)
                        .entrance(1)));
        assertEquals(
            "original",
            rooms(false).rooms.find(12)
                .edit(1, Action.REMOVE).error);
        assertArrayEquals(first.encode(), edit(copy, 2, Action.REMOVE).encode());
        for (CampusStyle style : CampusStyle.values()) if (style != CampusStyle.HYBRID)
            for (int id = 12; id < 16; id++) for (boolean alt : new boolean[] { true, false }) {
                Bay base = style.generate(id, START, alt);
                assertEquals(base.size(), style.originals(id, alt));
                for (int slot = 0; slot < base.size(); slot++) {
                    Bay turned = base.edit(slot, Action.MIRROR).bay;
                    CampusFloors f = START.patch(id, turned);
                    assertNotNull(f);
                    assertTrue(turned.same(CampusFloors.decode(f.encode()).rooms.find(id)));
                }
            }
    }
}
