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
import com.gtie.forge.CampusFinishCopy.Layer;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.CopyDoor;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.PlatformDraft.Finish;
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
    public void chooseAcrossTheAvenueThenReadBackTheExactDestination() {
        CampusFloors initial = pair();
        CampusCopy copy = preview(initial, PAGE, SiteReservations.EMPTY);
        assertEquals("A4", CampusCopy.address(CampusCopy.cell(copy.source.bay)));
        assertEquals("C4", CampusCopy.address(13));
        assertTrue(copy.choose(13));
        assertEquals(36, copy.count());
        copy.nearest(9, 16);
        assertEquals("X -31 … -24", copy.bounds(true));
        assertEquals("Z -3 … 4", copy.bounds(false));
        assertEquals("C4–C5", copy.sectors());
        assertEquals(13, copy.target.bay.id);
        assertEquals(5, copy.target.roomData().x);
        assertEquals(12, copy.target.roomData().z);
        assertEquals(copy.destination.left - 1, copy.lane.x);
        copy.turn();
        copy.cycleDoor();
        copy.cycleDoor();
        assertEquals(29, copy.target.roomData().access);
        assertEquals(1, copy.lane.depth);
        CampusPlan old = PLAN.attach(PAGE, "Works", initial);
        assertTrue(CampusLayout.allowed(old, PAGE, SiteReservations.EMPTY, copy.proposal));
        NBTTagCompound root = new NBTTagCompound();
        assertTrue(PLAN.store(root, old));
        CampusPlan next = old.attach(PAGE, "Works", copy.proposal);
        assertTrue(old.store(root, next));
        assertFalse(old.store(root, next));
        CampusFloors saved = CampusPlan.read(root, null).floors;
        assertArrayEquals(copy.proposal.encode(), saved.encode());
        assertTrue(
            initial.rooms.find(12)
                .same(saved.rooms.find(12)));
        assertEquals(
            36,
            new CampusTrim(
                saved.rooms.find(12)
                    .part(saved, 1, false)).count[CampusTrim.ALL]);
        Bay host = saved.rooms.find(13);
        for (int i = 0; i < 2; i++) {
            assertTrue(
                copy.neighbor(i)
                    .roomData()
                    .same(host.room(i)));
            assertTrue(
                copy.destination.entrance(i)
                    .same(host.entrance(i)));
        }
        assertEquals(3, host.size());
        assertEquals(6, host.room(2).trim);
        assertEquals(1, host.room(2).pose);
        assertEquals(CampusStyle.BOULEVARD, host.interior(2));
        assertNull(initial.rooms.find(13));
    }

    @Test
    public void changeOnlyCopyFittingsAndKeepDestinationPin() {
        Bay pinned = CampusRooms.generated(START, 13)
            .edit(1, Action.PIN).bay;
        CampusFloors initial = pair().patch(13, pinned);
        CampusCopy copy = preview(initial, PAGE, SiteReservations.EMPTY);
        assertTrue(copy.choose(13));
        assertTrue(copy.canAdapt());
        copy.nearest(9, 16);
        byte[] before = copy.proposal.encode();
        Room pipes = copy.target.roomData();
        copy.switchFittings();
        assertEquals(CampusStyle.ATRIUM, copy.target.bay.interior(2));
        assertTrue(
            copy.target.roomData()
                .same(pipes.decorate(pipes.finish & 63)));
        assertTrue(
            copy.target.bay.room(1)
                .same(pinned.room(1)));
        assertTrue(
            initial.rooms.find(12)
                .same(copy.proposal.rooms.find(12)));
        copy.switchFittings();
        assertArrayEquals(before, copy.proposal.encode());
        assertTrue(copy.choose(12));
        assertFalse(copy.canAdapt());
        assertTrue(pinned.same(copy.proposal.rooms.find(13)));
    }

    @Test
    public void floorMapUsesCentersAndExcludesVoidsAndProtectedRooms() {
        CampusFloors initial = pair().edit(1, "Upper", 96, 5);
        CampusCopy copy = preview(initial, PAGE, SiteReservations.EMPTY);
        Set<String> unique = new HashSet<>();
        for (int i = 0; i < 36; i++) {
            assertTrue(unique.add(CampusCopy.address(i)));
            Bay bay = copy.parcel(i);
            if (bay == null) continue;
            assertEquals(0, bay.level);
            assertEquals(i, CampusCopy.cell(bay));
            assertEquals(
                CampusPlan.label(PLAN.sector(PLAN.west + bay.left + 10, PLAN.north + bay.north + 10)),
                CampusCopy.address(i));
        }
        byte[] before = copy.proposal.encode();
        for (int index : new int[] { -1, 14, 15, 20, 21, 24, 26, 35, 36 }) {
            assertFalse(copy.choose(index));
            assertArrayEquals(before, copy.proposal.encode());
        }
        Part host = copy.parcel(13)
            .part(initial, 0, false);
        Pos point = new Pos(0, PLAN.west + host.x, host.y, PLAN.north + host.z);
        CampusCopy blocked = preview(initial, Survey.capture(point, point, p -> Cell.PRIVATE), SiteReservations.EMPTY);
        assertFalse(blocked.choose(13));
    }

    @Test
    public void serverRejectsChangedDestinationAndBothApproaches() {
        CampusFloors initial = pair();
        CampusPlan old = PLAN.attach(PAGE, "Works", initial);
        CampusCopy copy = preview(initial, PAGE, SiteReservations.EMPTY);
        assertTrue(copy.choose(13));
        for (int i = 0; i < 3; i++) {
            copy.nearest(9, 16);
            for (Part part : new Part[] { copy.target, copy.lane }) {
                Pos at = new Pos(0, PLAN.west + part.x, part.y, PLAN.north + part.z);
                for (Cell cell : new Cell[] { Cell.ACTIVE, Cell.CABLE, Cell.PRIVATE, Cell.UNKNOWN }) {
                    Survey survey = Survey.capture(at, at, p -> cell);
                    assertFalse(CampusLayout.allowed(old, survey, SiteReservations.EMPTY, copy.proposal));
                }
                Survey area = Survey.capture(at, new Pos(0, at.x + 7, at.y, at.z + 7), p -> Cell.AIR);
                SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(area, 0, 0, 0, 8, 8), false);
                assertFalse(CampusLayout.allowed(old, PAGE, sites, copy.proposal));
            }
            copy.cycleDoor();
        }
    }

    @Test
    public void frontageAndOrbitalFittingsCannotBeLostInTransit() {
        CampusFloors front = START.style(7, CampusStyle.ATRIUM);
        Bay windows = CampusRooms.generated(front, 30)
            .window(0, 1).bay;
        CampusLayout layout = new CampusLayout(PLAN, front.patch(30, windows), PAGE, SiteReservations.EMPTY);
        CampusCopy copy = new CampusCopy(layout, windows.part(front, 0, false));
        assertTrue(copy.choose(13));
        assertNull(copy.proposal);
        assertEquals("copyWindows", copy.error);
        CampusFloors orbital = START.style(0, CampusStyle.ORBITAL);
        Bay hull = CampusRooms.generated(orbital, 0);
        copy = new CampusCopy(
            new CampusLayout(PLAN, orbital, PAGE, SiteReservations.EMPTY),
            hull.part(orbital, 0, false));
        assertTrue(copy.choose(13));
        assertNull(copy.proposal);
        assertEquals("copyOrbital", copy.error);
    }

    private static CampusCopy transfer(CampusFloors initial) {
        CampusCopy move = preview(initial, PAGE, SiteReservations.EMPTY);
        move.toggleMove();
        assertNull(move.proposal);
        assertEquals("movePick", move.error);
        assertTrue(move.choose(13));
        move.nearest(9, 16);
        move.turn();
        move.cycleDoor();
        move.cycleDoor();
        assertNotNull(move.proposal);
        return move;
    }

    @Test
    public void atomicTransferKeepsEveryOtherRoomAndReopensOnTheSameDoor() {
        CampusFloors initial = pair();
        byte[] before = initial.encode();
        CampusCopy move = transfer(initial);
        CampusFloors result = move.proposal;
        assertArrayEquals(before, initial.encode());
        assertEquals(
            1,
            result.rooms.find(12)
                .size());
        assertEquals(
            3,
            result.rooms.find(13)
                .size());
        assertEquals(
            new CampusLayout(PLAN, initial, PAGE, SiteReservations.EMPTY).rooms,
            new CampusLayout(PLAN, result, PAGE, SiteReservations.EMPTY).rooms);
        CampusPlan old = PLAN.attach(PAGE, "Works", initial);
        assertTrue(CampusLayout.allowed(old, PAGE, SiteReservations.EMPTY, result));
        NBTTagCompound nbt = new NBTTagCompound();
        assertTrue(PLAN.store(nbt, old));
        CampusPlan updated = old.attach(PAGE, "Works", result);
        assertTrue(old.store(nbt, updated));
        assertFalse(old.store(nbt, updated));
        CampusFloors read = CampusPlan.read(nbt, null).floors;
        assertArrayEquals(result.encode(), read.encode());
        Bay a = read.rooms.find(12), c = read.rooms.find(13);
        assertTrue(
            a.room(0)
                .same(
                    initial.rooms.find(12)
                        .room(1)));
        assertEquals(2, a.part(read, 0, false).number);
        assertEquals(5, a.entrance(0).access);
        assertEquals(36, new CampusTrim(a.part(read, 0, false)).count[CampusTrim.ALL]);
        for (int i = 0; i < 2; i++) {
            assertTrue(
                c.room(i)
                    .same(move.destination.room(i)));
            assertTrue(
                c.entrance(i)
                    .same(move.destination.entrance(i)));
        }
        assertEquals(CampusStyle.BOULEVARD, c.interior(2));
        assertEquals(29, c.entrance(2).access);
        assertEquals(6, c.room(2).trim);
        assertEquals(1, c.room(2).pose);
        assertEquals("X -31 … -24", move.bounds(true));
        assertEquals("Z -3 … 4", move.bounds(false));
        move.toggleMove();
        assertTrue(
            move.proposal.rooms.find(12)
                .same(initial.rooms.find(12)));
        move.toggleMove();
        assertArrayEquals(read.encode(), move.proposal.encode());
        assertTrue(move.layout.canEdit(initial));
    }

    @Test
    public void floorPickerUsesElevationNotInsertionOrderAndCancelLeavesTargetAlone() {
        CampusFloors levels = pair().edit(1, "Labs", 100, 6)
            .edit(2, "Cellar", 60, 5);
        CampusCopy move = preview(levels, PAGE, SiteReservations.EMPTY);
        assertEquals(1, move.mapRank);
        assertTrue(move.browse(-1));
        assertFalse(move.browse(-1));
        assertEquals(2, move.mapLevel());
        assertEquals(12, move.destination.id);
        move.locate();
        assertEquals(0, move.mapLevel());
        assertTrue(move.browse(1));
        assertFalse(move.browse(1));
        assertTrue(move.choose(13));
        assertEquals(49, move.destination.id);
        assertEquals(100, move.target.y);
        assertEquals(5, move.target.height);
        assertTrue(
            move.proposal.rooms.find(12)
                .same(levels.rooms.find(12)));
        assertNotNull(CampusFloors.decode(move.proposal.encode()));
        move.toggleMove();
        assertNotNull(move.proposal);
        assertEquals(
            1,
            move.proposal.rooms.find(12)
                .size());
        assertEquals(
            3,
            move.proposal.rooms.find(49)
                .size());
        assertNull(move.proposal.rooms.find(13));
        assertTrue(
            CampusLayout.allowed(PLAN.attach(PAGE, "Works", levels), PAGE, SiteReservations.EMPTY, move.proposal));
        assertArrayEquals(
            move.proposal.encode(),
            CampusFloors.decode(move.proposal.encode())
                .encode());
    }

    @Test
    public void movedSiblingKeepsAutomaticAxisShapeAndAbilityToRestore() {
        CampusFloors levels = START.patch(
            12,
            CampusRooms.generated(START, 12)
                .edit(1, Action.MIRROR).bay);
        Bay original = levels.rooms.find(12);
        CampusFloors read = CampusFloors.decode(transfer(levels).proposal.encode());
        Bay single = read.rooms.find(12);
        assertTrue(
            original.entrance(1)
                .same(single.entrance(0)));
        assertFalse(
            single.room(0)
                .pinned());
        assertTrue(single.canRestore(0));
        Bay restored = single.restore(read, 0).bay;
        assertTrue(
            restored.room(0)
                .same(
                    CampusRooms.generated(START, 12)
                        .room(1)));
        CampusFloors again = read.patch(12, restored);
        assertNotNull(CampusFloors.decode(again.encode()));
        CampusCopy copy = preview(again, PAGE, SiteReservations.EMPTY);
        assertEquals("moveLast", copy.moveIssue());
        copy.toggleMove();
        assertTrue(copy.choose(13));
        assertEquals("moveLast", copy.error);
        assertNull(copy.proposal);
        assertNull(single.without(0));
        assertEquals("original", single.edit(0, Action.REMOVE).error);
    }

    @Test
    public void transferRefusesPinnedSourceAndServerChecksOldAndNewSites() {
        CampusFloors initial = pair();
        CampusCopy move = transfer(initial);
        Bay bay = initial.rooms.find(12);
        assertNull(bay.without(1));
        CampusCopy locked = new CampusCopy(move.layout, bay.part(initial, 1, false));
        locked.toggleMove();
        assertTrue(locked.choose(13));
        assertNull(locked.proposal);
        assertEquals("movePinned", locked.error);
        CampusFloors pinned = initial.patch(12, bay.edit(0, Action.PIN).bay);
        assertFalse(
            CampusLayout.allowed(PLAN.attach(PAGE, "Works", pinned), PAGE, SiteReservations.EMPTY, move.proposal));
        CampusPlan old = PLAN.attach(PAGE, "Works", initial);
        for (Part part : new Part[] { move.source, bay.part(initial, 0, true), move.target, move.lane }) {
            Pos at = new Pos(0, PLAN.west + part.x, part.y, PLAN.north + part.z);
            for (Cell cell : new Cell[] { Cell.ACTIVE, Cell.PRIVATE, Cell.UNKNOWN, Cell.CABLE }) {
                Survey changed = Survey.capture(at, at, p -> cell);
                assertFalse(CampusLayout.allowed(old, changed, SiteReservations.EMPTY, move.proposal));
            }
            Survey area = Survey.capture(at, new Pos(0, at.x + 7, at.y, at.z + 7), p -> Cell.AIR);
            SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(area, 0, 0, 0, 8, 8), false);
            assertFalse(CampusLayout.allowed(old, PAGE, sites, move.proposal));
        }
    }

    @Test
    public void fullHeightStaysInBandAndRechecksJustTheRaisedRoom() {
        CampusFloors initial = pair();
        CampusCopy move = transfer(initial);
        assertTrue(move.canRaise());
        byte[] low = move.proposal.encode();
        assertEquals(6, move.target.height);
        int absent = move.missing;
        move.toggleHeight();
        assertEquals(7, move.target.height);
        assertEquals(absent + 64, move.missing);
        assertNotNull(move.proposal);
        assertTrue(
            CampusLayout.allowed(PLAN.attach(PAGE, "Works", initial), PAGE, SiteReservations.EMPTY, move.proposal));
        byte[] high = move.proposal.encode();
        assertEquals(low.length, high.length);
        CampusFloors reopened = CampusFloors.decode(high);
        assertArrayEquals(high, reopened.encode());
        Bay host = reopened.rooms.find(13);
        assertEquals(7, host.part(reopened, 2, false).height);
        assertEquals(6, host.part(reopened, 1, false).height);
        assertTrue(
            host.room(2)
                .withTrim(1)
                .windows(3)
                .decorate(2).tall);
        for (int i = 0; i < high.length; i++) if (high[i] != low[i]) {
            high[i] ^= 32;
            assertNull(CampusFloors.decode(high));
        }
        move.toggleHeight();
        assertArrayEquals(low, move.proposal.encode());
    }

    @Test
    public void identityTagsAreCanonicalBoundedAndNeverRewriteLegacyParcels() {
        CampusFloors legacy = pair();
        assertArrayEquals(
            legacy.encode(),
            CampusFloors.decode(legacy.encode())
                .encode());
        CampusFloors moved = transfer(legacy).proposal;
        byte[] bytes = moved.encode();
        assertTrue(bytes.length <= CampusFloors.MAX_BYTES);
        int at = 0;
        while (at < bytes.length && (bytes[at] & 255) != 161) at++;
        assertTrue(at + 1 < bytes.length);
        assertEquals(161, bytes[at + 1] & 255);
        for (int index : new int[] { at, at + 1 }) {
            byte[] malformed = bytes.clone();
            malformed[index] ^= 32;
            assertNull(CampusFloors.decode(malformed));
            malformed[index] ^= (byte) 160;
            assertNull(CampusFloors.decode(malformed));
        }
        Bay b = moved.rooms.find(12);
        Bay refilled = b.copies(
            legacy.rooms.find(12)
                .room(0),
            0,
            CopyDoor.DEFAULT,
            v -> true)
            .get(0);
        CampusFloors filled = moved.patch(12, refilled);
        assertEquals(2, refilled.part(filled, 0, false).number);
        assertEquals(1, refilled.part(filled, 1, false).number);
        assertArrayEquals(
            filled.encode(),
            CampusFloors.decode(filled.encode())
                .encode());
        byte[] dup = filled.encode();
        dup[at + 7] |= 32;
        assertNull(CampusFloors.decode(dup));
    }

    private static CampusCopy atC4(CampusFloors initial) {
        CampusCopy preview = preview(initial, PAGE, SiteReservations.EMPTY);
        assertTrue(preview.choose(13));
        return preview;
    }

    @Test
    public void exchangeBothShapesAtOnceAndRecoverThePinnedHall() {
        CampusFloors initial = pair();
        CampusCopy base = atC4(initial);
        byte[] original = initial.encode(), pending = base.proposal.encode();
        CampusExchange swap = new CampusExchange(base, 0, false);
        assertNull(swap.forward.proposal);
        assertNull(swap.back.proposal);
        assertNotNull(swap.proposal);
        assertEquals(6, swap.back.target.width);
        assertEquals(10, swap.back.target.depth);
        assertEquals(8, swap.forward.target.width);
        swap.forward.nearest(9, 16);
        swap.forward.turn();
        swap.forward.cycleDoor();
        swap.forward.cycleDoor();
        swap.forward.toggleHeight();
        swap.check();
        assertNotNull(swap.proposal);
        assertEquals("X -31 … -24", swap.forward.bounds(true));
        assertEquals("Z -3 … 4", swap.forward.bounds(false));
        assertEquals(29, swap.forward.target.roomData().access);
        assertEquals(16, new CampusTrim(swap.forward.target).count[CampusTrim.ALL]);
        assertEquals(1, swap.forward.target.roomData().pose);
        assertEquals(CampusStyle.BOULEVARD, swap.forward.target.bay.interior(0));
        assertEquals(CampusStyle.ATRIUM, swap.back.target.bay.interior(0));
        assertTrue(
            swap.back.target.bay.room(1)
                .same(base.source.bay.room(1)));
        assertEquals(36, new CampusTrim(swap.back.target.bay.part(initial, 1, false)).count[CampusTrim.ALL]);
        assertTrue(
            swap.forward.target.bay.entrance(1)
                .same(base.destination.entrance(1)));
        CampusPlan old = PLAN.attach(PAGE, "Works", initial);
        assertTrue(CampusLayout.allowed(old, PAGE, SiteReservations.EMPTY, swap.proposal));
        CampusPlan updated = old.attach(PAGE, "Works", swap.proposal);
        assertTrue(CampusLayout.allowed(updated, PAGE, SiteReservations.EMPTY, initial));
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(PLAN.store(data, old));
        assertTrue(old.store(data, updated));
        assertFalse(old.store(data, updated));
        CampusFloors loaded = CampusPlan.read(data, null).floors;
        assertArrayEquals(swap.proposal.encode(), loaded.encode());
        assertEquals(base.layout.rooms, new CampusLayout(PLAN, loaded, PAGE, SiteReservations.EMPTY).rooms);
        assertArrayEquals(original, initial.encode());
        assertArrayEquals(pending, base.proposal.encode());
    }

    @Test
    public void noSpareSlotOrIntermediateCopyNeeded() {
        CampusFloors initial = pair();
        Bay c = CampusRooms.generated(initial, 13);
        Bay three = c.copies(new Room(5, 8, 4, 4, 0, 0), 0, CopyDoor.DEFAULT, v -> true)
            .get(0);
        Bay full = three.copies(new Room(5, 14, 4, 4, 0, 0), 0, CopyDoor.DEFAULT, v -> true)
            .get(0);
        CampusFloors crowded = initial.patch(13, full);
        assertNotNull(crowded);
        CampusCopy base = atC4(crowded);
        assertEquals("full", base.error);
        CampusExchange swap = new CampusExchange(base, 0, false);
        assertNotNull(swap.proposal);
        assertEquals(
            4,
            swap.proposal.rooms.find(13)
                .size());
        for (int i = 1; i < 4; i++) assertTrue(
            full.entrance(i)
                .same(
                    swap.proposal.rooms.find(13)
                        .entrance(i)));
        CampusExchange small = new CampusExchange(base, 2, true);
        assertNotNull(small.proposal);
        assertTrue(
            small.proposal.rooms.find(13)
                .room(2)
                .sameShape(full.room(2)));
        assertNull(base.proposal);
        assertEquals("full", base.error);
    }

    @Test
    public void refitPreservesDimensionsDoorsAndCeilingsOnBothFloors() {
        CampusFloors levels = pair().edit(1, "Upper", 90, 6);
        CampusCopy base = preview(levels, PAGE, SiteReservations.EMPTY);
        assertTrue(base.browse(1));
        assertTrue(base.choose(13));
        CampusExchange swap = new CampusExchange(base, 0, true).next();
        assertEquals(1, swap.partner.slot);
        assertEquals(0, swap.next().partner.slot);
        assertNotNull(swap.proposal);
        assertEquals(90, swap.forward.target.y);
        assertEquals(80, swap.back.target.y);
        assertEquals(6, swap.forward.target.roomData().trim);
        assertEquals(0, swap.back.target.roomData().trim);
        for (CampusCopy leg : new CampusCopy[] { swap.forward, swap.back }) {
            assertEquals(1, leg.count());
            assertEquals(leg.destination.part(levels, leg.slot, false).height, leg.target.height);
            assertTrue(
                leg.destination.room(leg.slot)
                    .sameShape(leg.target.roomData()));
            assertEquals(leg.destination.entrance(leg.slot).access, leg.target.bay.entrance(leg.slot).access);
            assertEquals(leg.source.bay.interior(leg.source.slot), leg.target.bay.interior(leg.slot));
            assertNotNull(leg.lane);
        }
        assertArrayEquals(
            swap.proposal.encode(),
            CampusFloors.decode(swap.proposal.encode())
                .encode());
    }

    @Test
    public void exchangeRefusesEitherPinAndChecksBothOriginalAndIncomingApproaches() {
        CampusFloors initial = pair();
        CampusPlan old = PLAN.attach(PAGE, "Works", initial);
        CampusCopy base = atC4(initial);
        CampusCopy locked = new CampusCopy(base.layout, base.source.bay.part(initial, 1, false));
        assertTrue(locked.choose(13));
        CampusCopy blocked = atC4(initial.patch(13, base.destination.edit(0, Action.PIN).bay));
        for (boolean refit : new boolean[] { false, true }) {
            assertNull(new CampusExchange(locked, 0, refit).proposal);
            CampusExchange denied = new CampusExchange(blocked, 0, refit);
            assertNull(denied.proposal);
            assertEquals("swapPinned", denied.error);
            CampusExchange swap = new CampusExchange(base, 0, refit);
            assertNotNull(swap.proposal);
            for (CampusCopy leg : new CampusCopy[] { swap.forward, swap.back }) {
                for (Part part : new Part[] { leg.target, leg.lane, leg.source,
                    leg.source.bay.part(initial, leg.source.slot, true) }) {
                    Pos p = new Pos(0, PLAN.west + part.x, part.y, PLAN.north + part.z);
                    for (Cell cell : new Cell[] { Cell.ACTIVE, Cell.CABLE, Cell.UNKNOWN, Cell.PRIVATE }) {
                        assertFalse(
                            CampusLayout
                                .allowed(old, Survey.capture(p, p, v -> cell), SiteReservations.EMPTY, swap.proposal));
                    }
                    Survey area = Survey.capture(p, new Pos(0, p.x + 7, p.y, p.z + 7), v -> Cell.AIR);
                    assertFalse(
                        CampusLayout.allowed(
                            old,
                            PAGE,
                            SiteReservations.EMPTY.with(PlatformDraft.local(area, 0, 0, 0, 8, 8), false),
                            swap.proposal));
                }
            }
        }
    }

    @Test
    public void directoryKeepsDoorFourAcrossFloorsAndDispatchesBothSwaps() {
        CampusFloors levels = pair().edit(1, "Upper", 90, 6);
        CampusCopy original = atC4(levels);
        CampusDirectory list = new CampusDirectory(original.layout, 0, original.source, true);
        byte[] before = levels.encode();
        assertEquals("movePick", list.issue());
        assertNull(list.exchange(true));
        assertTrue(list.pick(13));
        assertEquals(3, list.selected.number);
        assertTrue(list.select(1));
        for (int pass = 0; pass < 3; pass++) {
            assertEquals(4, list.selected.number);
            assertEquals(pass == 1 ? 90 : 80, list.selected.y);
            assertEquals(list.selected.width * list.selected.depth * list.selected.height, list.review.missing);
            assertEquals(0, list.review.solid);
            assertNull(list.issue());
            assertEquals(1, list.selected.slot);
            CampusExchange refit = list.exchange(true);
            assertNotNull(refit.proposal);
            assertEquals(4, refit.partner.number);
            assertEquals(list.selected.bay.id, refit.forward.destination.id);
            assertTrue(
                refit.forward.target.roomData()
                    .sameShape(list.selected.roomData()));
            assertArrayEquals(
                refit.proposal.encode(),
                CampusFloors.decode(refit.proposal.encode())
                    .encode());
            assertTrue(
                CampusLayout.allowed(PLAN.attach(PAGE, "Works", levels), PAGE, SiteReservations.EMPTY, refit.proposal));
            if (pass < 2) assertTrue(list.browse(pass == 0 ? 1 : -1));
        }
        assertFalse(list.browse(-1));
        assertTrue(list.select(0));
        assertArrayEquals(
            new CampusExchange(original, 0, false).proposal.encode(),
            list.exchange(false).proposal.encode());
        assertArrayEquals(before, levels.encode());
    }

    @Test
    public void directoryPicksActualFootprintsAndNeverPromotesNavigationIntoAnEdit() {
        CampusCopy original = atC4(pair());
        CampusDirectory list = new CampusDirectory(original.layout, 0, null, false);
        assertEquals("copyChoose", list.issue());
        assertFalse(list.pick(-1));
        assertFalse(list.pick(36));
        assertTrue(list.pick(13));
        Part first = list.selected;
        assertTrue(original.layout.parts.contains(first));
        Room r = first.roomData();
        assertTrue(list.footprint(r.x, r.z));
        assertTrue(list.footprint(r.x + r.w - 1, r.z + r.d - 1));
        assertFalse(list.footprint(r.x + r.w, r.z));
        assertFalse(list.footprint(r.x, r.z + r.d));
        assertFalse(list.footprint(-1, r.z));
        assertFalse(list.footprint(20, r.z));
        assertTrue(list.selected == first);
        Room second = first.bay.room(1);
        assertTrue(list.footprint(second.x, second.z));
        assertEquals(4, list.selected.number);
        assertEquals("X -35 … -18", CampusCopy.bounds(PLAN, list.selected, true));
        assertNull(list.exchange(false));
        assertFalse(list.select(2));
        assertNull(list.selected);
        assertNull(list.review);
        assertEquals("pickDoor", list.issue());
    }

    @Test
    public void directoryDropsMissingDoorsAndClosedAddressesWithoutReusingTheOldTarget() {
        CampusFloors levels = pair().edit(1, "Upper", 90, 6);
        Bay original = CampusRooms.generated(levels, 49);
        levels = levels.patch(49, original.without(0));
        assertNotNull(levels);
        CampusCopy base = atC4(levels);
        CampusDirectory list = new CampusDirectory(base.layout, 0, base.source, true);
        assertTrue(list.pick(13));
        assertEquals(3, list.selected.number);
        assertTrue(list.browse(1));
        assertNull(list.selected);
        assertNull(list.review);
        assertNull(list.exchange(false));
        assertTrue(list.select(0));
        assertEquals(4, list.selected.number);
        assertTrue(list.browse(-1));
        assertEquals(1, list.selected.slot);
        assertEquals(4, list.selected.number);
        assertTrue(list.pick(35));
        assertEquals("roomClosed", list.issue());
        assertNull(list.selected);
        assertNull(list.exchange(false));
    }

    @Test
    public void directoryNeverDisclosesASiblingOfARestrictedRoomOrExchangesPins() {
        CampusFloors initial = pair();
        CampusCopy base = atC4(initial);
        CampusCopy blocked = atC4(initial.patch(13, base.destination.edit(0, Action.PIN).bay));
        CampusDirectory locked = new CampusDirectory(blocked.layout, 0, blocked.source, true);
        assertTrue(locked.pick(13));
        assertEquals("swapPinned", locked.issue());
        assertNull(locked.exchange(true));
        assertTrue(locked.select(1));
        assertNotNull(locked.exchange(true).proposal);
        for (Part part : new Part[] { base.neighbor(0), base.destination.part(initial, 0, true) }) {
            Pos p = new Pos(0, PLAN.west + part.x, part.y, PLAN.north + part.z);
            for (Cell cell : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.CABLE, Cell.ACTIVE }) {
                CampusCopy hidden = preview(initial, Survey.capture(p, p, v -> cell), SiteReservations.EMPTY);
                CampusDirectory list = new CampusDirectory(hidden.layout, 0, hidden.source, true);
                assertTrue(list.pick(13));
                assertNull(list.parcel(13));
                assertFalse(list.select(1));
                assertNull(list.selected);
                assertNull(list.review);
                assertNull(list.exchange(false));
                assertNull(list.copyFinish());
            }
        }
    }

    private static CampusDirectory directory(CampusFloors floors, int origin, int slot) {
        CampusLayout view = new CampusLayout(PLAN, floors, PAGE, SiteReservations.EMPTY);
        for (Part part : view.parts) if (part.room() && part.bay != null && part.bay.id == origin && part.slot == slot)
            return new CampusDirectory(view, part.level, part, true);
        throw new AssertionError("hidden source");
    }

    private static CampusDirectory resume(CampusFinishCopy copy) {
        CampusLayout layout = new CampusLayout(
            copy.layout.plan,
            copy.proposal,
            copy.layout.page,
            SiteReservations.EMPTY);
        for (Part p : layout.parts) {
            if (p.bay != null && p.room() && p.bay.id == copy.before.bay.id && p.slot == copy.before.slot) {
                CampusDirectory series = CampusDirectory.resume(copy, layout, p);
                assertNotNull(series);
                assertTrue(series.repeating());
                assertTrue(series.focus == p);
                assertTrue(series.selected == p);
                assertTrue(series.layout.parts.contains(series.source));
                assertFalse(series.source == copy.source);
                return series;
            }
        }
        throw new AssertionError("hidden target");
    }

    private static CampusFinishCopy firstFinish(CampusFloors levels, boolean fittingsOnly) {
        CampusDirectory start = directory(levels, 12, 0);
        assertTrue(start.pick(13));
        assertTrue(start.select(1));
        CampusFinishCopy first = start.copyFinish();
        if (fittingsOnly) {
            first.toggleAll();
            first.toggle(Layer.FITTINGS);
        }
        assertNotNull(first.proposal);
        return first;
    }

    @Test
    public void finishComparisonKeepsTheOtherDoorAndTheOriginalDraft() {
        CampusFloors original = pair();
        byte[] bytes = original.encode();
        CampusFinishCopy copy = firstFinish(original, true);
        CampusFinishView context = new CampusFinishView(copy);
        assertTrue(context.available());
        assertTrue(context.toggle());
        assertEquals(4, context.pair.anchor.number);
        Part other = context.pair.other();
        assertEquals(3, other.number);
        assertEquals(13, other.bay.id);
        assertTrue(context.select(true));
        assertTrue(context.walls());
        assertTrue(context.guides());
        assertTrue(context.sheet());
        assertTrue(context.sheet());
        assertTrue(context.toggle());
        assertFalse(context.open);
        assertTrue(context.toggle());
        assertEquals(CampusSection.Walls.ONE, context.walls);
        assertTrue(context.guides);
        assertTrue(
            context.row(true)
                .startsWith("> C4 #3"));
        assertEquals(copy.before, context.pair.anchor);
        assertTrue(
            other.bay.room(0)
                .same(copy.after.bay.room(0)));
        assertEquals(other.bay.entrance(0).access, copy.after.bay.entrance(0).access);
        assertEquals(copy.before.bay.entrance(1).access, copy.after.bay.entrance(1).access);
        assertEquals(CampusStyle.ATRIUM, copy.before.bay.interior(1));
        assertEquals(CampusStyle.BOULEVARD, copy.after.bay.interior(1));
        assertArrayEquals(bytes, original.encode());
        assertArrayEquals(copy.proposal.encode(), resume(copy).layout.floors.encode());
    }

    @Test
    public void enteringThePeerAtEyeHeightDoesNotRotateTheTargetOrChangeTheProposal() {
        CampusFinishCopy copy = firstFinish(pair(), true);
        CampusFinishView context = new CampusFinishView(copy);
        CampusInterior original = new CampusInterior();
        byte[] accepted = copy.proposal.encode();
        assertTrue(context.toggle());
        assertTrue(context.turn(original));
        assertTrue(context.select(true));
        assertTrue(context.entrance());
        assertTrue(context.doorway());
        assertTrue(context.inside());
        assertTrue(context.turn(original));
        assertEquals(1, original.offset());
        assertTrue(context.select(false));
        assertTrue(context.inside());
        assertFalse(context.pick(42, 72));
        assertTrue(context.doorway());
        assertFalse(context.inside());
        assertTrue(context.toggle());
        assertFalse(context.open);
        assertEquals(4, copy.after.number);
        assertEquals(3, context.pair.other().number);
        assertArrayEquals(accepted, copy.proposal.encode());
    }

    @Test
    public void projectedDoorMatchesBothThresholdBlocksAtEveryHeading() {
        CampusFinishCopy copy = firstFinish(pair(), true);
        CampusPair rooms = new CampusPair(copy.layout, copy.before);
        Part peer = rooms.other();
        int size = CampusSection.WIDTH * CampusSection.HEIGHT;
        int[] image = new int[size];
        float[] depth = new float[size];
        assertEquals("B4", CampusPlan.label(PLAN.sector(PLAN.west + copy.after.x, PLAN.north + copy.after.z)));
        assertEquals(
            "C4",
            CampusPlan.label(PLAN.sector(PLAN.west + copy.after.x + copy.after.width - 1, PLAN.north + copy.after.z)));
        for (CampusSection.Walls walls : CampusSection.Walls.values()) {
            CampusSection view = new CampusSection(copy.after, peer, copy.after, walls, true);
            for (int heading = 0; heading < 4; heading++) {
                view.paint(image, depth, heading);
                for (Part p : new Part[] { peer, copy.after }) {
                    CampusSection.Door door = view.door(p);
                    assertNotNull(door);
                    assertEquals(1, door.lastX - door.x + door.lastZ - door.z);
                    CampusTrim trim = new CampusTrim(p);
                    assertTrue(trim.threshold(door.x - p.x, door.z - p.z));
                    assertTrue(trim.threshold(door.lastX - p.x, door.lastZ - p.z));
                    // The entrance to #3 is south of Z=0, though its footprint starts north of it.
                    assertEquals(p == peer ? -21 : -35, PLAN.west + door.x);
                    assertEquals(p == peer ? -20 : -35, PLAN.west + door.lastX);
                    assertEquals(p == peer ? 3 : -12, PLAN.north + door.z);
                    assertEquals(p == peer ? 3 : -11, PLAN.north + door.lastZ);
                }
                assertNull(view.door(copy.before));
                assertTrue(
                    java.util.Arrays.stream(image)
                        .anyMatch(c -> c == (0xff000000 | GalleryScene.CYAN)));
            }
        }
    }

    @Test
    public void proposalBillComparesMaterialsEvenWhenTheColumnOrderChanges() {
        CampusFloors levels = pair();
        Bay host = CampusRooms.generated(levels, 13)
            .trim(1, 1, false).bay.trim(0, 2, false).bay;
        CampusFinishCopy copy = firstFinish(levels.patch(13, host), false);
        CampusPair rooms = new CampusPair(copy.layout, copy.before);
        CampusPair.Schedule before = rooms.schedule();
        CampusPair.Schedule after = new CampusPair.Schedule(copy.after, rooms.other());
        assertEquals(Finish.BRICK, before.first);
        assertEquals(Finish.QUARTZ, before.second);
        assertEquals(Finish.QUARTZ, after.first);
        assertNull(after.second);
        assertEquals(before.rooms[1], after.rooms[1]);
        assertEquals(before.rooms[0], after.rooms[0]);
        assertTrue(after.amount(-1, null) > 0);
        assertEquals(0, after.amount(-1, Finish.BRICK));
        assertEquals(
            before.amount(-1, Finish.BRICK),
            after.amount(-1, Finish.QUARTZ) - before.amount(-1, Finish.QUARTZ) + after.amount(-1, null));
        for (Finish item : new Finish[] { Finish.BRICK, Finish.QUARTZ, Finish.COBBLE, null }) {
            int sum = 0;
            for (int sector = before.step(-1, 1); sector >= 0; sector = before.step(sector, 1)) {
                assertEquals(before.step(sector, 1), after.step(sector, 1));
                sum += after.amount(sector, item) - before.amount(sector, item);
            }
            assertEquals(after.amount(-1, item) - before.amount(-1, item), sum);
        }
        assertTrue(before.amount(28, Finish.BRICK) > 0);
        assertTrue(before.amount(29, Finish.BRICK) > 0);
    }

    @Test
    public void aPartialParcelCannotBeAnAnchorOrAStreetNeighbour() {
        CampusFloors original = pair();
        Bay bay = CampusRooms.generated(original, 13);
        Part room = bay.part(original, 0, false);
        Pos blocked = new Pos(0, PLAN.west + room.x, room.y, PLAN.north + room.z);
        for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.ACTIVE, Cell.CABLE, Cell.UNKNOWN }) {
            CampusLayout layout = preview(
                original,
                Survey.capture(blocked, blocked, p -> cell),
                SiteReservations.EMPTY).layout;
            int siblings = 0;
            for (Part part : layout.parts) {
                if (!part.room() || part.bay == null || part.level != 0) continue;
                CampusPair comparison = new CampusPair(layout, part);
                if (part.bay.id == 13) {
                    siblings++;
                    assertNull(comparison.other());
                }
                for (Part peer : comparison.neighbours) assertTrue(peer.bay.id != 13);
            }
            assertEquals(1, siblings);
        }
    }

    @Test
    public void repeatOnlyFittingsOnAnotherFloorAndRestoreOneEditAtATime() {
        CampusFloors original = pair().edit(1, "Gallery", 90, 5);
        byte[] before = original.encode();
        CampusFinishCopy lower = firstFinish(original, true);
        byte[] checkpoint = lower.proposal.encode();
        CampusDirectory series = resume(lower);
        assertNull(series.exchange(true));
        assertNull(series.copyFinish().proposal);
        assertNull(CampusDirectory.resume(lower, lower.layout, lower.before));
        assertNull(CampusDirectory.resume(lower, series.layout, lower.before));
        CampusLayout stale = new CampusLayout(
            PLAN.attach(PAGE, "Works", original),
            lower.proposal,
            PAGE,
            SiteReservations.EMPTY);
        CampusDirectory staleView = new CampusDirectory(stale, 0, null, false);
        assertTrue(staleView.pick(13));
        assertTrue(staleView.select(1));
        assertNull(CampusDirectory.resume(lower, stale, staleView.selected));
        CampusFinishCopy upper = series.matchingDoor(1);
        assertNotNull(upper);
        assertTrue(upper.focus == series.focus);
        assertEquals(90, upper.before.y);
        assertEquals(4, upper.before.number);
        assertEquals(12, upper.source.bay.id);
        assertTrue(upper.includes(Layer.FITTINGS));
        assertFalse(upper.includes(Layer.LEDGE));
        assertArrayEquals(checkpoint, series.layout.floors.encode());
        assertTrue(
            original.rooms.find(12)
                .same(upper.proposal.rooms.find(12)));
        for (int id : new int[] { 13, 49 }) {
            Bay host = upper.proposal.rooms.find(id);
            assertEquals(CampusStyle.BOULEVARD, host.interior(1));
            assertEquals(0, host.room(1).trim);
            assertTrue(
                CampusRooms.generated(original, id)
                    .room(0)
                    .same(host.room(0)));
        }
        CampusDirectory both = resume(upper);
        assertNull(both.matchingDoor(-1));
        assertTrue(both.selected == both.focus);
        assertArrayEquals(
            checkpoint,
            CampusFloors.decode(checkpoint)
                .encode());
        assertNull(lower.proposal.rooms.find(49));
        assertArrayEquals(before, original.encode());
    }

    @Test
    public void verticalLookupSkipsMissingPinnedAndEqualDoorsInElevationOrder() {
        CampusFloors stack = pair().edit(1, "Roof", 120, 5)
            .edit(2, "Locked", 90, 5)
            .edit(3, "Offices", 100, 5)
            .edit(4, "Labs", 110, 5);
        stack = stack.patch(
            85,
            CampusRooms.generated(stack, 85)
                .edit(1, Action.PIN).bay);
        stack = stack.patch(
            121,
            CampusRooms.generated(stack, 121)
                .without(1));
        stack = stack.patch(
            157,
            CampusRooms.generated(stack, 157)
                .edit(1, Action.INTERIOR).bay);
        CampusDirectory series = resume(firstFinish(stack, true));
        assertNull(series.matchingDoor(0));
        assertNull(series.matchingDoor(-1));
        CampusFinishCopy copy = series.matchingDoor(1);
        assertNotNull(copy);
        assertEquals(120, copy.before.y);
        assertEquals(49, copy.before.bay.id);
        assertEquals(4, copy.before.number);
        assertNull(series.matchingDoor(-1));
        assertTrue(series.selected == copy.before);
        assertTrue(
            copy.proposal.rooms.find(85)
                .same(stack.rooms.find(85)));
        assertTrue(
            copy.proposal.rooms.find(121)
                .same(stack.rooms.find(121)));
        assertTrue(
            copy.proposal.rooms.find(157)
                .same(stack.rooms.find(157)));
    }

    @Test
    public void verticalSearchAndDifferenceCountIgnoreAPartiallyHiddenParcel() {
        CampusFloors floors = pair().edit(1, "Restricted", 90, 5)
            .edit(2, "Above", 100, 5);
        // Protection covers whole columns. Only the intermediate floor has the affected sibling.
        for (int id : new int[] { 13, 85 }) floors = floors.patch(
            id,
            CampusRooms.generated(floors, id)
                .without(0));
        Part hidden = CampusRooms.generated(floors, 49)
            .part(floors, 0, false);
        Pos p = new Pos(0, PLAN.west + hidden.x, hidden.y, PLAN.north + hidden.z);
        for (Cell block : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE, Cell.CABLE }) {
            CampusCopy base = preview(floors, Survey.capture(p, p, v -> block), SiteReservations.EMPTY);
            CampusDirectory start = new CampusDirectory(base.layout, 0, base.source, true);
            assertTrue(start.pick(13));
            assertEquals(4, start.selected.number);
            CampusDirectory series = resume(start.copyFinish());
            CampusFinishCopy upper = series.matchingDoor(1);
            assertNotNull(upper);
            assertEquals(100, upper.before.y);
            assertTrue(series.browse(-1));
            assertNull(series.selected);
            assertEquals(0, series.differentSlots(13));
            assertNull(series.copyFinish());
        }
    }

    @Test
    public void matchingSettingsSurviveAnIntermediateRoomAndVisitsDoNotCommit() {
        CampusFloors original = pair().edit(1, "Gallery", 90, 6)
            .edit(2, "Roof", 100, 6);
        original = original.patch(
            49,
            CampusRooms.generated(original, 49)
                .trim(1, 6, false).bay);
        CampusDirectory series = resume(firstFinish(original, false));
        CampusFinishCopy gallery = series.matchingDoor(1);
        assertEquals(90, gallery.before.y);
        assertFalse(gallery.differs(Layer.LEDGE));
        assertTrue(
            gallery.selection()
                .contains(Layer.LEDGE));
        CampusDirectory above = resume(gallery);
        CampusFinishCopy next = above.matchingDoor(1);
        assertEquals(100, next.before.y);
        assertTrue(next.includes(Layer.LEDGE));
        assertEquals(6, next.after.roomData().trim);
        next.toggleAll();
        assertNull(next.proposal);
        assertTrue(
            above.copyFinish()
                .includes(Layer.LEDGE));
        assertNull(above.layout.floors.rooms.find(85));
    }

    @Test
    public void floorDifferencesWrapOnceWithNoSourcePinOrClosedParcel() {
        CampusDirectory series = resume(firstFinish(pair(), true));
        assertEquals(0, series.differentSlots(12));
        assertEquals(1, series.differentSlots(13));
        assertEquals(0, series.differentSlots(35));
        assertTrue(series.pick(35));
        assertNull(series.copyFinish());
        assertNull(series.matchingDoor(1));
        int count = series.differentRooms();
        assertTrue(count > 0);
        Set<Integer> seen = new HashSet<>();
        byte[] snapshot = series.layout.floors.encode();
        Part first = null;
        for (int i = 0; i < count; i++) {
            CampusFinishCopy next = series.nextDifference();
            if (i == 0) first = next.before;
            assertTrue(seen.add(next.before.bay.id * CampusRooms.CAPACITY + next.before.slot));
            assertFalse(
                next.before.roomData()
                    .pinned());
            assertTrue(next.includes(Layer.FITTINGS));
            assertFalse(next.includes(Layer.LEDGE));
        }
        assertTrue(series.nextDifference().before == first);
        assertArrayEquals(snapshot, series.layout.floors.encode());
        assertTrue(series.pick(13));
        CampusDirectory changed = resume(series.copyFinish());
        assertEquals(count - 1, changed.differentRooms());
        assertEquals(0, changed.differentSlots(13));
        assertTrue(changed.pick(12));
        assertEquals("dressSource", changed.issue());
        assertNull(changed.copyFinish());
        assertTrue(changed.select(1));
        assertEquals("swapPinned", changed.issue());
        assertNull(changed.copyFinish());
    }

    @Test
    public void siblingCopyRebindsTheSamePinnedDonorAndLeavesItsDoorIntact() {
        CampusDirectory list = directory(pair(), 12, 1);
        assertTrue(list.select(0));
        CampusDirectory repeat = resume(list.copyFinish());
        assertTrue(repeat.source.bay == repeat.focus.bay);
        assertTrue(
            repeat.source.roomData()
                .same(list.source.roomData()));
        assertEquals(5, repeat.source.roomData().access);
        assertTrue(repeat.pick(13));
        assertNull(repeat.exchange(false));
        assertTrue(repeat.copyFinish().source == repeat.source);
    }

    @Test
    public void copyFinishToExistingDoorAndReopenWithoutExchangingAnything() {
        CampusFloors initial = pair();
        byte[] bytes = initial.encode();
        CampusDirectory list = directory(initial, 12, 0);
        assertTrue(list.pick(13));
        assertTrue(list.select(1));
        CampusFinishCopy copy = list.copyFinish();
        assertNotNull(copy.proposal);
        assertEquals(4, copy.after.number);
        assertEquals(18, copy.after.width);
        assertEquals(6, copy.after.depth);
        assertTrue(
            copy.before.roomData()
                .sameShape(copy.after.roomData()));
        assertEquals(copy.before.height, copy.after.height);
        assertTrue(
            copy.before.bay.entrance(1)
                .sameShape(copy.after.bay.entrance(1)));
        assertEquals(copy.before.bay.entrance(1).access, copy.after.bay.entrance(1).access);
        assertTrue(
            copy.before.bay.room(0)
                .same(copy.after.bay.room(0)));
        assertEquals(CampusStyle.BOULEVARD, copy.after.bay.interior(1));
        assertEquals(6, copy.after.roomData().trim);
        assertTrue(copy.source.bay.same(copy.proposal.rooms.find(12)));
        CampusPlan old = PLAN.attach(PAGE, "Works", initial);
        assertTrue(CampusLayout.allowed(old, PAGE, SiteReservations.EMPTY, copy.proposal));
        CampusPlan update = old.attach(PAGE, "Works", copy.proposal);
        NBTTagCompound nbt = new NBTTagCompound();
        assertTrue(PLAN.store(nbt, old));
        assertTrue(old.store(nbt, update));
        assertFalse(old.store(nbt, update));
        CampusFloors read = CampusPlan.read(nbt, null).floors;
        assertArrayEquals(copy.proposal.encode(), read.encode());
        assertArrayEquals(bytes, initial.encode());
        assertEquals(list.layout.rooms, new CampusLayout(PLAN, read, PAGE, SiteReservations.EMPTY).rooms);
        CampusDirectory reopened = directory(read, 12, 0);
        assertTrue(reopened.pick(13));
        assertTrue(reopened.select(1));
        CampusFinishCopy duplicate = reopened.copyFinish();
        assertEquals("swapSame", duplicate.error);
        assertNull(duplicate.proposal);
    }

    @Test
    public void eachSubsetStartsFromUnchangedDestinationAndPreservesItsHeightAndAccess() {
        CampusFloors initial = pair();
        Bay a = initial.rooms.find(12);
        Room host = CampusRooms.generated(initial, 13)
            .room(1);
        Room donor = a.room(0)
            .decorate(((host.finish ^ 63) & 63) | 128);
        initial = initial.patch(12, a.refit(0, donor));
        byte[] before = initial.encode();
        CampusDirectory list = directory(initial, 12, 0);
        assertTrue(list.pick(13));
        assertTrue(list.select(1));
        CampusFinishCopy copy = list.copyFinish();
        assertTrue(copy.toggleAll());
        assertNull(copy.proposal);
        for (int mask = 0; mask < 64; mask++) {
            int bits = 0;
            for (Layer layer : Layer.values()) {
                boolean on = (mask & (1 << layer.ordinal())) != 0;
                assertTrue(copy.differs(layer));
                if (on != copy.includes(layer)) assertTrue(copy.toggle(layer));
                if (on) bits |= layer.mask;
            }
            if (mask == 0) {
                assertEquals("dressChoose", copy.error);
                assertNull(copy.after);
                continue;
            }
            assertNotNull(copy.proposal);
            Room changed = copy.after.roomData();
            assertTrue(host.sameShape(changed));
            assertEquals(host.tall, changed.tall);
            assertEquals(host.access, changed.access);
            assertEquals((host.finish & ~bits) | (donor.finish & bits), changed.finish);
            assertEquals(copy.includes(Layer.LEDGE) ? donor.trim : host.trim, changed.trim);
            assertArrayEquals(before, initial.encode());
            assertTrue(
                copy.proposal.rooms.find(12)
                    .same(initial.rooms.find(12)));
        }
        assertTrue(copy.toggleAll());
        assertNull(copy.proposal);
        assertTrue(copy.toggleAll());
        assertNotNull(copy.proposal);
    }

    @Test
    public void lockedSourceCanBeReadButNeverOverwrittenEvenInTheSameParcel() {
        CampusDirectory list = directory(pair(), 12, 0);
        assertNull(list.copyFinish());
        assertTrue(list.select(1));
        assertNull(list.copyFinish());
        assertTrue(list.pick(35));
        assertNull(list.copyFinish());
        CampusDirectory locked = directory(pair(), 12, 1);
        assertTrue(locked.select(0));
        assertNull(locked.exchange(true));
        CampusFinishCopy copy = locked.copyFinish();
        assertNotNull(copy.proposal);
        assertEquals(CampusStyle.ATRIUM, copy.after.bay.interior(0));
        assertTrue(
            copy.source.roomData()
                .same(copy.after.bay.room(1)));
        assertTrue(
            copy.source.bay.entrance(1)
                .same(copy.after.bay.entrance(1)));
    }

    @Test
    public void incompatibleWindowsAndOrbitalFurnitureCanBeExcludedWithoutLosingTheRest() {
        CampusFloors front = START.style(7, CampusStyle.ATRIUM);
        Bay windows = CampusRooms.generated(front, 30)
            .window(0, 1).bay.trim(0, 6, false).bay;
        CampusDirectory list = directory(front.patch(30, windows), 30, 0);
        assertTrue(list.pick(13));
        CampusFinishCopy copy = list.copyFinish();
        assertEquals("copyWindows", copy.error);
        assertNull(copy.proposal);
        assertTrue(copy.toggle(Layer.WINDOWS));
        assertNotNull(copy.proposal);
        assertEquals(0, copy.after.roomData().panes);
        assertEquals(6, copy.after.roomData().trim);
        assertTrue(copy.toggle(Layer.WINDOWS));
        assertNull(copy.proposal);
        assertNull(copy.after);
        CampusFloors orbital = START.style(0, CampusStyle.ORBITAL);
        Bay ship = CampusRooms.generated(orbital, 0)
            .trim(0, 5, false).bay;
        list = directory(orbital.patch(0, ship), 0, 0);
        assertTrue(list.pick(13));
        copy = list.copyFinish();
        assertEquals("copyOrbital", copy.error);
        assertTrue(copy.toggle(Layer.FITTINGS));
        assertNotNull(copy.proposal);
        assertEquals(CampusStyle.ATRIUM, copy.after.bay.interior(0));
        assertEquals(5, copy.after.roomData().trim);
    }

    @Test
    public void orbitalFittingsDoNotSilentlyChangeOnTheWayBack() {
        CampusFloors levels = pair().style(0, CampusStyle.ORBITAL);
        CampusCopy base = preview(levels, PAGE, SiteReservations.EMPTY);
        assertTrue(base.choose(0));
        for (boolean refit : new boolean[] { false, true }) {
            CampusExchange swap = new CampusExchange(base, 0, refit);
            assertNull(swap.proposal);
            assertEquals("copyOrbital", swap.back.error);
        }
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
        assertTrue(copy.choose(13));
        assertNotNull(copy.proposal);
        assertTrue(copy.choose(12));
        assertEquals("full", copy.error);
        assertNull(copy.proposal);
    }
}
