package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.Change;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusRoomsTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, 48, 80, 48));
    private static final CampusFloors LEVELS = CampusFloors.EMPTY.edit(0, "Works", 80, 5)
        .edit(1, "Deck", 85, 5)
        .swap(0);

    private static Survey local(int x, int z, Cell cell) {
        Pos pos = new Pos(0, PLAN.west + x, 80, PLAN.north + z);
        return Survey.capture(pos, pos, p -> cell);
    }

    private static CampusFloors change(CampusFloors levels, int slot, Action action) {
        Change change = CampusRooms.layout(levels, 0)
            .edit(slot, action);
        assertNull(change.error);
        CampusFloors next = levels.patch(0, change.bay);
        assertNotNull(next);
        return next;
    }

    @Test
    public void editAtZeroAndPreserveLockedApproachAcrossAnotherPageAndRegeneration() {
        assertEquals(-16, PLAN.west);
        Survey page = local(63, 66, Cell.ACTIVE);
        CampusPlan legacy = PLAN.attach(page, "Works", LEVELS);
        CampusFloors pinned = change(LEVELS, 0, Action.PIN);
        Bay initial = pinned.rooms.find(0);
        Part lane = initial.part(pinned, 0, true);
        assertEquals(Kind.ACCESS, lane.kind);
        assertEquals(2, lane.depth);
        assertEquals(23, lane.x + lane.width);
        assertEquals("pinned", initial.edit(0, Action.TURN).error);
        assertEquals("pinned", initial.edit(1, Action.RESET).error);
        assertNull(pinned.edit(0, "Works", 79, 5));
        assertNotNull(pinned.edit(0, "Foundry", 80, 5));
        CampusFloors crowded = change(change(pinned, 1, Action.NORTH), 1, Action.NORTH);
        assertEquals(
            "overlap",
            crowded.rooms.find(0)
                .edit(1, Action.NORTH).error);
        CampusFloors moved = pinned;
        for (int i = 0; i < 10; i++) moved = change(moved, 1, Action.NARROW);
        moved = change(moved, 1, Action.TURN);
        moved = change(moved, 1, Action.MIRROR);
        moved = change(moved, 1, Action.COPY);
        Part before = moved.rooms.find(0)
            .part(moved, 2, false);
        assertEquals(-6, PLAN.west + before.x);
        assertTrue(before.x + before.width > 16);
        moved = change(moved, 2, Action.EAST);
        assertEquals(
            5,
            moved.rooms.find(0)
                .room(2).pose);
        assertTrue(CampusLayout.allowed(legacy, page, SiteReservations.EMPTY, moved));
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(PLAN.store(owner, legacy));
        CampusPlan saved = legacy.attach(page, "Works", moved);
        assertTrue(legacy.store(owner, saved));
        assertFalse(legacy.store(owner, legacy.attach(page, "Works", pinned)));
        CampusPlan loaded = CampusPlan.read((NBTTagCompound) owner.copy(), null);
        assertArrayEquals(moved.encode(), loaded.floors.encode());
        Survey other = local(50, 65, Cell.AIR);
        CampusFloors refreshed = loaded.floors.swap(0);
        assertTrue(CampusLayout.allowed(loaded, other, SiteReservations.EMPTY, refreshed));
        assertTrue(loaded.store(owner, loaded.attach(other, "Works", refreshed)));
        CampusPlan after = CampusPlan.read(owner, null);
        assertTrue(
            moved.rooms.find(0)
                .same(after.floors.rooms.find(0)));
        assertTrue(
            initial.room(0)
                .same(
                    after.floors.rooms.find(0)
                        .room(0)));
        CampusLayout actual = new CampusLayout(after, after.floors, other, SiteReservations.EMPTY);
        int pieces = 0;
        for (Part p : actual.parts) if (p.bay != null && p.bay.id == 0) {
            if (p.kind == Kind.ACCESS) assertEquals(lane.x, p.x);
            if (p.slot == 2) assertEquals(-5, PLAN.west + p.x);
            pieces++;
        }
        assertEquals(4, pieces);
        CampusFloors removed = change(after.floors, 2, Action.REMOVE);
        assertEquals(
            2,
            removed.rooms.find(0)
                .size());
        assertTrue(change(change(removed, 0, Action.PIN), 0, Action.RESET).rooms.empty());
    }

    @Test
    public void protectedCellsAndReservationsBlockRoomOrDoorChanges() {
        Survey page = local(63, 66, Cell.ACTIVE);
        CampusPlan legacy = PLAN.attach(page, "Works", LEVELS);
        CampusFloors changed = change(LEVELS, 0, Action.PIN);
        for (Cell cell : new Cell[] { Cell.CABLE, Cell.ACTIVE, Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED }) {
            Survey blocked = local(22, 5, cell);
            assertFalse(CampusLayout.allowed(legacy, blocked, SiteReservations.EMPTY, changed));
            assertFalse(new CampusLayout(legacy, LEVELS, blocked, SiteReservations.EMPTY).canEdit(changed));
            CampusLayout suppressed = new CampusLayout(legacy, changed, blocked, SiteReservations.EMPTY);
            for (Part p : suppressed.parts) if (p.bay != null && p.bay.id == 0) assertEquals(1, p.slot);
        }
        Survey sitePage = Survey.capture(
            new Pos(0, PLAN.west + 22, 80, PLAN.north + 2),
            new Pos(0, PLAN.west + 29, 80, PLAN.north + 9),
            p -> Cell.AIR);
        SiteReservations locked = SiteReservations.EMPTY.with(PlatformDraft.local(sitePage, 0, 0, 0, 8, 8), false);
        assertFalse(CampusLayout.allowed(legacy, page, locked, changed));
        CampusPlan fixed = legacy.attach(page, "Works", changed);
        assertFalse(CampusLayout.allowed(fixed, page, locked, LEVELS));
        assertTrue(CampusLayout.allowed(fixed, page, locked, changed));
        CampusFloors shifted = LEVELS.edit(0, "Works", 79, 5);
        assertFalse(CampusLayout.allowed(fixed, page, SiteReservations.EMPTY, shifted));
    }

    @Test
    public void chooseAnotherAvenueOrOffsetDoorAroundLiveColumns() {
        Bay first = CampusRooms.layout(LEVELS, 0);
        Bay pinned = first.edit(0, Action.PIN).bay;
        assertEquals(5, pinned.room(0).access);
        assertEquals(
            0.0,
            pinned.room(0)
                .opening(),
            0.0);
        // The entire Z exit would cut through the second workshop.
        assertEquals("path", pinned.edit(0, Action.REROUTE).error);
        Survey blocked = local(22, 5, Cell.ACTIVE);
        CampusPlan legacy = PLAN.attach(blocked, "Works", LEVELS);
        CampusLayout layout = new CampusLayout(legacy, LEVELS, blocked, SiteReservations.EMPTY);
        Bay around = layout.editRoom(first.part(LEVELS, 0, false), Action.PIN).bay;
        assertTrue(
            around.room(0)
                .alongX());
        assertTrue(
            around.room(0)
                .opening() != 0);
        assertTrue(CampusLayout.allowed(legacy, blocked, SiteReservations.EMPTY, LEVELS.patch(0, around)));
        assertFalse(CampusLayout.allowed(legacy, blocked, SiteReservations.EMPTY, LEVELS.patch(0, pinned)));
        for (int q = 0; q < 4; q++) {
            Bay source = new Bay(q, q == 1, new Room(6, 6, 8, 8, 5, 0, 57), new Room(0, 0, 4, 4, 0, 0));
            assertTrue(source.valid(LEVELS));
            Bay a = source.edit(0, Action.PIN).bay;
            Bay b = a.edit(0, Action.REROUTE).bay;
            Room route = b.room(0);
            assertTrue(
                a.room(0)
                    .alongX());
            assertFalse(route.alongX());
            assertEquals(0.0, route.opening(), 0.0);
            assertTrue(
                source.room(0)
                    .same(route.withAccess(0)));
            assertEquals((q & 2) == 0 ? 14 : -source.curb(), route.lane(q, source.curb()).z);
            assertTrue(b.edit(0, Action.REROUTE).bay.same(a));
            assertEquals("path", a.edit(0, Action.REROUTE, proposal -> false).error);
        }
    }

    @Test
    public void collisionWithApproachIsDifferentFromWallAndCopyCapacity() {
        Room left = new Room(0, 0, 6, 6, 0, 1);
        Room right = new Room(12, 2, 6, 6, 0, 0);
        Bay bay = new Bay(0, true, left, right);
        assertTrue(bay.valid(LEVELS));
        assertEquals("path", bay.edit(1, Action.NORTH).error);
        assertEquals("edge", bay.edit(1, Action.EAST).bay.edit(1, Action.EAST).bay.edit(1, Action.EAST).error);
        assertEquals("original", bay.edit(1, Action.REMOVE).error);
        Bay four = bay.edit(1, Action.COPY).bay.edit(1, Action.COPY).bay;
        assertTrue(four.valid(LEVELS));
        assertEquals("full", four.edit(1, Action.COPY).error);
        assertFalse(new Bay(0, true, left, new Room(12, 1, 6, 6, 0, 0)).valid(LEVELS));
        assertFalse(new Bay(0, true, left, new Room(0, 1, 6, 6, 0, 0)).valid(LEVELS));
    }

    @Test
    public void allAutomaticRoomsProduceLegalIsolatedEdits() {
        CampusFloors floors = CampusModelView.proposal(80, new String[] { "A", "B", "C", "D", "E" });
        for (int variant = 0; variant < 2; variant++) {
            CampusLayout layout = new CampusLayout(PLAN, floors, local(65, 65, Cell.AIR), SiteReservations.EMPTY);
            for (Part room : layout.parts) if (room.bay != null) {
                Bay bay = room.bay;
                assertTrue(bay.valid(floors));
                Change pinned = bay.edit(room.slot, Action.PIN);
                if (pinned.error != null) {
                    assertEquals("path", pinned.error);
                    continue;
                }
                assertTrue(pinned.bay.valid(floors));
                Part lane = pinned.bay.part(floors, room.slot, true);
                assertTrue(lane.width == 2 || lane.depth == 2);
                for (Part p : layout.parts)
                    if (p.level == room.level) assertFalse(lane.meets(p.x, p.z, p.width, p.depth));
            }
            for (int d = 0; d < 9; d++) if (d != 4) floors = floors.swap(d);
        }
    }

    @Test
    public void interiorSurvivesReloadWithAutomaticDoorsAndNoChangesToNeighbours() {
        Survey page = local(63, 66, Cell.ACTIVE);
        for (CampusStyle style : CampusStyle.values()) {
            CampusFloors base = LEVELS.style(0, style);
            Bay before = CampusRooms.layout(base, 0);
            Room door = CampusAvenue.entrance(before.part(base, 0, false));
            CampusFloors edited = base;
            int choices = style == CampusStyle.ORBITAL ? 4 : 3;
            for (int i = 0; i < choices; i++) {
                Bay previous = CampusRooms.layout(edited, 0);
                edited = change(edited, 0, Action.INTERIOR);
                CampusPlan plan = PLAN.attach(page, "Works", base);
                assertTrue(CampusLayout.allowed(plan, page, SiteReservations.EMPTY, edited));
                NBTTagCompound owner = new NBTTagCompound();
                assertTrue(PLAN.store(owner, plan));
                assertTrue(plan.store(owner, plan.attach(page, "Works", edited)));
                Bay bay = CampusPlan.read(owner, PLAN).floors.rooms.find(0);
                assertEquals(style, bay.template);
                assertFalse(previous.interior(0) == bay.interior(0));
                assertEquals(before.room(0).finish, bay.room(0).finish & 63);
                assertTrue(
                    door.decorate(bay.room(0).finish)
                        .same(CampusAvenue.entrance(bay.part(edited, 0, false))));
                for (int slot = 1; slot < bay.size(); slot++) assertTrue(
                    bay.room(slot)
                        .same(before.room(slot)));
                assertTrue(bay.same(CampusRooms.layout(edited.preset(CampusStyle.ORBITAL, 0), 0)));
                assertEquals(i == choices - 1, before.same(bay));
            }
        }
    }

    @Test
    public void fittingsRespectProtectedColumnsPinsAndTemplateBounds() {
        Survey page = local(63, 66, Cell.ACTIVE);
        CampusFloors fitted = change(LEVELS, 0, Action.INTERIOR);
        CampusPlan plan = PLAN.attach(page, "Works", LEVELS);
        for (Cell c : new Cell[] { Cell.ACTIVE, Cell.UNKNOWN, Cell.PRIVATE, Cell.CABLE })
            assertFalse(CampusLayout.allowed(plan, local(5, 5, c), SiteReservations.EMPTY, fitted));
        CampusFloors pinned = change(fitted, 0, Action.PIN);
        assertEquals(
            "pinned",
            pinned.rooms.find(0)
                .edit(0, Action.INTERIOR).error);
        assertFalse(
            CampusLayout.allowed(
                plan.attach(page, "Works", pinned),
                page,
                SiteReservations.EMPTY,
                change(LEVELS, 0, Action.PIN)));
        CampusFloors racks = change(LEVELS.style(0, CampusStyle.BOULEVARD), 0, Action.INTERIOR);
        byte[] encoded = racks.encode();
        int count = 3;
        int flags = 8;
        assertEquals(count, encoded[flags] & 7);
        for (int marker : new int[] { 0, 2, 4, 5, 6, 7 }) {
            byte[] corrupt = encoded.clone();
            corrupt[flags] = (byte) (128 | marker << 3 | count);
            assertNull(CampusFloors.decode(corrupt));
        }
        encoded[flags + 1]--;
        assertNull(CampusFloors.decode(encoded));
    }

    @Test
    public void oneWallChoiceKeepsFittingsAndDoorAcrossReopenAndCannotRepaintAPin() {
        CampusFloors base = change(LEVELS.style(0, CampusStyle.ATRIUM), 0, Action.INTERIOR);
        Bay before = base.rooms.find(0);
        for (Action action : new Action[] { Action.BRICK, Action.QUARTZ, Action.GRAPHITE }) {
            CampusFloors next = change(base, 0, action);
            Bay restored = CampusFloors.decode(next.encode()).rooms.find(0);
            assertEquals(
                action == Action.BRICK ? 1 : action == Action.QUARTZ ? 2 : 3,
                restored.room(0)
                    .wall());
            assertEquals(before.room(0).finish & ~3, restored.room(0).finish & ~3);
            assertEquals(
                CampusAvenue.entrance(before.part(base, 0, false)).access,
                CampusAvenue.entrance(restored.part(next, 0, false)).access);
            assertTrue(
                before.room(1)
                    .same(restored.room(1)));
        }
        CampusFloors pinned = change(LEVELS, 0, Action.PIN);
        assertEquals(
            "pinned",
            pinned.rooms.find(0)
                .edit(0, Action.BRICK).error);
        Survey page = local(63, 66, Cell.ACTIVE);
        CampusFloors forged = change(change(LEVELS, 0, Action.BRICK), 0, Action.PIN);
        assertFalse(CampusLayout.allowed(PLAN.attach(page, "Works", pinned), page, SiteReservations.EMPTY, forged));
    }

    @Test
    public void designChoicesRemainLocalAndCopiesCanDiverge() {
        CampusFloors next = LEVELS;
        for (int i = 0; i < 10; i++) next = change(next, 1, Action.NARROW);
        next = next.patch(
            0,
            next.rooms.find(0)
                .trim(1, 6, false).bay);
        for (Action a : new Action[] { Action.WALL, Action.LIGHT, Action.LIGHT, Action.GLASS, Action.PLANTS,
            Action.TURN, Action.MIRROR, Action.COPY }) next = change(next, 1, a);
        Bay bay = next.rooms.find(0);
        assertEquals(0, bay.room(0).finish);
        assertEquals(57, bay.room(1).finish);
        assertEquals(57, bay.room(2).finish);
        assertEquals(5, bay.room(2).pose);
        next = change(change(next, 2, Action.WALL), 2, Action.PIN).swap(0);
        Bay restored = CampusFloors.decode(next.encode()).rooms.find(0);
        assertEquals(57, restored.room(1).finish);
        assertEquals(58, restored.room(2).finish);
        assertEquals(6, restored.room(1).trim);
        assertEquals(6, restored.room(2).trim);
        assertEquals(0, restored.room(0).trim);
        assertTrue(
            restored.room(2)
                .pinned());
        assertEquals("pinned", restored.edit(2, Action.GLASS).error);
        for (int style = 0; style < 64; style++) {
            Room decorated = bay.room(0)
                .decorate(style);
            assertEquals(
                style,
                decorated.wall() + 4 * decorated.light()
                    + (decorated.glass() ? 16 : 0)
                    + (decorated.planted() ? 32 : 0));
        }
    }

    @Test
    public void trimIsIndependentOfFittingsAndFollowsTheWallOnlyAfterReset() {
        for (CampusStyle style : CampusStyle.values()) {
            CampusFloors initial = change(LEVELS.style(0, style), 0, Action.INTERIOR);
            Bay original = initial.rooms.find(0);
            byte[] legacy = initial.encode();
            assertArrayEquals(
                legacy,
                CampusFloors.decode(legacy)
                    .encode());
            for (int code = 0; code < 8; code++) {
                Bay changed = original.trim(0, code, false).bay;
                CampusFloors edited = initial.patch(0, changed);
                assertEquals(legacy.length, edited.encode().length);
                Bay saved = CampusFloors.decode(edited.encode()).rooms.find(0);
                assertTrue(saved.same(changed));
                assertEquals(code, saved.room(0).trim);
                assertTrue(
                    original.room(0)
                        .withTrim(code)
                        .same(saved.room(0)));
                assertTrue(
                    original.room(1)
                        .same(saved.room(1)));
                assertEquals(
                    CampusAvenue.entrance(original.part(initial, 0, false)).access,
                    CampusAvenue.entrance(saved.part(edited, 0, false)).access);
                Bay painted = saved.edit(0, Action.WALL).bay;
                assertEquals(code, painted.room(0).trim);
                CampusTrim ledge = new CampusTrim(painted.part(edited, 0, false));
                if ((code & 3) == 0) assertEquals(CampusFacade.finish(painted, 0), ledge.material);
                else assertEquals(code & 3, CampusTrim.code(ledge.material));
                Bay reset = saved.trim(0, 0, false).bay;
                assertArrayEquals(
                    legacy,
                    initial.patch(0, reset)
                        .encode());
            }
            Bay shared = original.trim(0, 6, true).bay;
            assertEquals(
                2,
                shared.room(0)
                    .wall());
            assertEquals(4, shared.room(0).trim);
        }
    }

    @Test
    public void trimTagIsCanonicalAndChangesCannotSlipPastPinsOrProtectedColumns() {
        CampusFloors base = change(LEVELS, 0, Action.WALL);
        Bay bay = base.rooms.find(0);
        assertEquals("edge", bay.trim(0, 8, false).error);
        assertEquals("edge", bay.trim(0, -1, false).error);
        CampusFloors painted = base.patch(0, bay.trim(0, 6, false).bay);
        byte[] old = base.encode(), next = painted.encode();
        int changes = 0;
        for (int i = 0; i < old.length; i++) if (old[i] != next[i]) {
            changes++;
            byte[] broken = next.clone();
            broken[i] = old[i];
            assertNull(CampusFloors.decode(broken));
        }
        assertEquals(2, changes);
        CampusFloors locked = change(base, 0, Action.PIN);
        assertEquals(
            "pinned",
            locked.rooms.find(0)
                .trim(0, 6, false).error);
        Survey page = local(63, 66, Cell.ACTIVE);
        assertFalse(
            CampusLayout.allowed(
                PLAN.attach(page, "Works", locked),
                page,
                SiteReservations.EMPTY,
                change(painted, 0, Action.PIN)));
        for (Cell c : new Cell[] { Cell.ACTIVE, Cell.CABLE, Cell.PRIVATE, Cell.UNKNOWN }) assertFalse(
            CampusLayout.allowed(PLAN.attach(page, "Works", base), local(5, 5, c), SiteReservations.EMPTY, painted));
    }

    @Test
    public void boundedCanonicalExtensionAndMalformedRooms() {
        CampusFloors max = CampusFloors.EMPTY;
        for (int i = 0; i < 8; i++) max = max.edit(i, "ABCDEFGHIJK" + i, i * 32, 32);
        max = max.swap(0)
            .place(23, 23);
        assertEquals(220, max.encode().length);
        Room[] rooms = { new Room(0, 0, 5, 5, 0, 0), new Room(10, 0, 5, 5, 1, 0), new Room(0, 10, 5, 5, 2, 0),
            new Room(10, 10, 5, 5, 7, 0) };
        for (int i = 0; i < 24; i++) {
            int id = i / 4 * 36 + i % 4;
            max = max.patch(id, new Bay(id, true, rooms));
        }
        assertEquals(965, max.encode().length); // Legacy maximum, without district styles.
        CampusFloors styled = max.style(8, CampusStyle.ORBITAL);
        assertEquals(968, styled.encode().length);
        CampusFloors full = styled.preset(CampusStyle.TERRACES, 1);
        assertEquals(970, full.encode().length);
        CampusFloors painted = full.paint(1, 1);
        assertEquals(CampusFloors.MAX_BYTES, painted.encode().length);
        assertArrayEquals(
            full.encode(),
            CampusFloors.decode(full.encode())
                .encode());
        assertArrayEquals(
            styled.encode(),
            CampusFloors.decode(styled.encode())
                .encode());
        assertNull(max.patch(6, new Bay(6, true, rooms)));
        assertArrayEquals(
            max.encode(),
            CampusFloors.decode(max.encode())
                .encode());
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeLong(42);
            PlatformBook.writeName(buf, "ABCDEFGHIJKL");
            max.write(buf);
            assertEquals(998, buf.readableBytes());
            assertEquals(24, CampusSync.decode(2, buf).floors.rooms.size());
            buf.clear();
            buf.writeLong(42);
            PlatformBook.writeName(buf, "ABCDEFGHIJKL");
            styled.write(buf);
            assertEquals(1001, buf.readableBytes());
            assertEquals(CampusStyle.ORBITAL, CampusSync.decode(2, buf).floors.style(8));
            buf.readerIndex(0);
            buf.writeByte(0);
            assertNull(CampusSync.decode(2, buf));
            buf.clear();
            buf.writeLong(42);
            PlatformBook.writeName(buf, "ABCDEFGHIJKL");
            full.write(buf);
            assertEquals(1003, buf.readableBytes());
            assertArrayEquals(full.encode(), CampusSync.decode(2, buf).floors.encode());
            buf.clear();
            buf.writeLong(42);
            PlatformBook.writeName(buf, "ABCDEFGHIJKL");
            painted = change(painted, 0, Action.INTERIOR);
            for (int i = 0; i < 24; i++) {
                int id = i / 4 * 36 + i % 4;
                Bay lit = painted.rooms.find(id);
                for (int slot = 0; slot < 4; slot++) lit = lit.trim(slot, 7, false).bay;
                painted = painted.patch(id, lit);
            }
            painted.write(buf);
            assertEquals(1005, buf.readableBytes());
            assertArrayEquals(painted.encode(), CampusSync.decode(2, buf).floors.encode());
            buf.readerIndex(0);
            buf.writeByte(0);
            assertNull(CampusSync.decode(2, buf));
        } finally {
            buf.release();
        }
        byte[] encoded = max.encode();
        for (int i = 0; i < encoded.length; i++) assertNull(CampusFloors.decode(Arrays.copyOf(encoded, i)));
        // Count, first bay ID, room count, position, span, pose, door, duplicate second ID.
        for (int[] at : new int[][] { { 4, 0 }, { 4, 25 }, { 5, 2 }, { 6, 16 }, { 7, 0 }, { 7, 5 }, { 8, 20 },
            { 10, 3 }, { 12, 8 }, { 13, 255 }, { 14, 64 }, { 37, 0 } }) {
            byte[] corrupt = encoded.clone();
            corrupt[at[0]] = (byte) at[1];
            assertNull(Arrays.toString(at), CampusFloors.decode(corrupt));
        }
    }
}
