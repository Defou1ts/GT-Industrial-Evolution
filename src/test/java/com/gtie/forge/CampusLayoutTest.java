package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusCamera.Box;
import com.gtie.forge.CampusCamera.Mode;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusLayoutTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, -1, 80, 16));
    private static final String[] NAMES = { "Works", "Gallery", "Terrace", "Services", "Water" };
    private static final CampusFloors LEVELS = CampusModelView.proposal(80, NAMES);

    private static Pos at(int x, int y, int z) {
        return new Pos(0, PLAN.west + x, y, PLAN.north + z);
    }

    private static Survey blank() {
        return Survey.capture(at(0, 80, 0), at(7, 81, 7), p -> Cell.AIR);
    }

    private static CampusLayout concept(CampusFloors levels) {
        return new CampusLayout(PLAN, levels, blank(), SiteReservations.EMPTY);
    }

    private static List<String> shape(CampusLayout model, int d) {
        List<String> parts = new ArrayList<>();
        for (Part a : model.parts) if (a.district == d) parts.add(
            a.kind + "/"
                + a.level
                + "/"
                + a.number
                + "/"
                + a.x
                + "/"
                + a.z
                + "/"
                + a.width
                + "/"
                + a.depth
                + "/"
                + a.height);
        return parts;
    }

    @Test
    public void districtEditsDoNotMoveCoresOrOtherWings() {
        CampusLayout base = concept(LEVELS);
        assertEquals(5, LEVELS.size());
        assertEquals(
            3,
            CampusModelView.proposal(0, NAMES)
                .size());
        assertEquals(
            3,
            CampusModelView.proposal(255, NAMES)
                .size());
        assertEquals(
            1,
            CampusModelView.proposal(255, NAMES)
                .get(0).height);
        assertTrue(base.rooms > 140);
        assertArrayEquals(new int[] { 4, 3, 0, 1, 2 }, base.order);
        for (int d = 0; d < 9; d++) {
            if (d == 4) {
                assertNull(LEVELS.swap(d));
                continue;
            }
            CampusLayout changed = concept(LEVELS.swap(d));
            for (int i = 0; i < 9; i++) assertEquals(i != d, shape(base, i).equals(shape(changed, i)));
            assertArrayEquals(
                LEVELS.encode(),
                changed.floors.swap(d)
                    .encode());
        }
        for (int i = 0; i < 256; i++) {
            CampusFloors f = LEVELS;
            for (int j = 0; j < 9; j++) if ((i & CampusFloors.bit(j)) != 0) f = f.swap(j);
            assertEquals(i, CampusFloors.decode(f.encode()).wings);
        }
        CampusFloors other = LEVELS;
        for (int d = 0; d < 9; d++) if (d != 4) other = other.swap(d);
        for (CampusLayout model : Arrays.asList(base, concept(other))) {
            int cores = 0, shafts = 0;
            for (Part a : model.parts) {
                assertTrue(a.x >= 0 && a.z >= 0 && a.x + a.width <= 144 && a.z + a.depth <= 144);
                assertTrue(
                    a.height > 0 && a.y + a.height <= model.floors.get(a.level)
                        .top() + 1);
                assertFalse(a.meets(60, 60, 24, 24));
                if (a.kind == Kind.CORE) cores++;
                if (a.kind == Kind.RISER) shafts++;
                for (Part b : model.parts)
                    if (a != b && a.level == b.level) assertFalse(a.meets(b.x, b.z, b.width, b.depth));
            }
            assertEquals(20, cores);
            assertEquals(20, shafts);
        }
    }

    @Test
    public void localAccessAndReservationsSupersedeTheSuggestion() {
        Survey page = Survey.capture(at(0, 80, 0), at(31, 83, 31), p -> {
            if (p.x == PLAN.west + 31) return Cell.IDLE;
            if (p.z == PLAN.north + 30) return Cell.PRIVATE;
            return p.y == 80 ? Cell.BLOCK : Cell.AIR;
        });
        Survey sitePage = Survey.capture(at(50, 80, 2), at(57, 80, 9), p -> Cell.AIR);
        SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(sitePage, 0, 0, 0, 8, 8), false);
        CampusLayout model = new CampusLayout(PLAN, LEVELS, page, sites);
        assertTrue(model.skipped > 0);
        assertFalse(CampusLayout.allowed(PLAN, page, sites, LEVELS.swap(0)));
        assertFalse(CampusLayout.allowed(PLAN, page, sites, LEVELS.swap(1)));
        assertTrue(CampusLayout.allowed(PLAN, page, sites, LEVELS.swap(3)));
        int inspected = 0;
        for (Part a : model.parts) {
            assertFalse(a.meets(50, 2, 8, 8));
            assertFalse(a.meets(30, 0, 3, 33));
            assertFalse(a.meets(0, 29, 33, 3));
            if (a.number == 1 && a.district == 0 && a.level == 0 && a.room()) {
                assertEquals(18 * 18, model.review(a).solid);
                assertEquals(18 * 18 * 8, model.review(a).missing);
                inspected++;
            }
            if (a.district == 7) assertEquals(a.width * a.depth * a.height, model.review(a).missing);
        }
        assertEquals(1, inspected);
        assertEquals(0, PLAN.slice(page, 99).total);
    }

    @Test
    public void dispatchRoomCanSpanSectorsWithoutDisplacingAdjacentPlans() {
        Part original = CampusLayout.post(LEVELS, false);
        assertEquals(3, original.x / 16);
        assertEquals(4, (original.x + original.width - 1) / 16);
        assertEquals(3, original.z / 16);
        CampusLayout base = concept(LEVELS);
        for (int pose = 0; pose < 24; pose++) {
            CampusFloors moved = LEVELS.place(pose, 23 - pose);
            CampusFloors reopened = CampusFloors.decode(moved.encode());
            assertTrue(moved.samePost(reopened));
            CampusLayout edited = concept(reopened);
            assertEquals(base.rooms + 1, edited.rooms);
            assertEquals(base.parts.size() + 1, edited.parts.size());
            for (int d = 0; d < 9; d++) if (d != 4) assertEquals(shape(base, d), shape(edited, d));
            for (Part a : edited.parts) if (a.kind == Kind.POST) {
                assertEquals(0, a.level);
                assertEquals(57, a.z + a.depth);
                assertEquals(35, a.width * a.depth);
                assertTrue(a.number == 1 ? a.x >= 57 && a.x + a.width <= 70 : a.x >= 75 && a.x + a.width <= 87);
                for (Part b : edited.parts)
                    if (a != b && a.level == b.level) assertFalse(a.meets(b.x, b.z, b.width, b.depth));
            }
        }
        assertNull(LEVELS.place(24, 0));
        assertNull(LEVELS.place(0, 24));
        assertNull(CampusFloors.decode(new byte[] { 64, 1, 1 }));
        for (byte[] bytes : new byte[][] { { 65, 24, 0, 1, 2, 1, 0, 65 }, { 65, 1, 25, 1, 2, 1, 0, 65 },
            { 65, 0, 0, 1, 2, 1, 0, 65 } }) assertNull(CampusFloors.decode(bytes));
        CampusPlan saved = PLAN.attach(blank(), "Plant", LEVELS);
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(PLAN.store(owner, saved));
        CampusFloors moved = LEVELS.place(21, 5);
        assertTrue(saved.store(owner, saved.attach(blank(), "Plant", moved)));
        assertTrue(moved.samePost(CampusPlan.read(owner, null).floors));
        assertFalse(saved.store(owner, saved.attach(blank(), "Plant", LEVELS)));
    }

    @Test
    public void dispatchEditChecksBothPadsAndMarginAgainstTheServerPage() {
        CampusPlan saved = PLAN.attach(blank(), "Plant", LEVELS);
        for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.NETWORK, Cell.ACTIVE,
            Cell.CABLE }) {
            Survey blocked = Survey.capture(at(70, 80, 54), at(70, 80, 54), pos -> cell);
            assertFalse(CampusLayout.allowed(saved, blocked, SiteReservations.EMPTY, LEVELS.place(16, -1)));
            assertTrue(CampusLayout.allowed(saved, blocked, SiteReservations.EMPTY, LEVELS.place(8, -1)));
            Survey old = Survey.capture(at(66, 80, 54), at(66, 80, 54), pos -> cell);
            assertFalse(CampusLayout.allowed(saved, old, SiteReservations.EMPTY, LEVELS.place(8, -1)));
        }
        Survey page = Survey.capture(at(77, 80, 50), at(84, 80, 57), pos -> Cell.AIR);
        SiteReservations locked = SiteReservations.EMPTY.with(PlatformDraft.local(page, 0, 0, 0, 8, 8), false);
        assertFalse(CampusLayout.allowed(saved, page, locked, LEVELS.place(5, 5)));
        assertTrue(CampusLayout.allowed(saved, page, locked, LEVELS.place(5, -1)));
        assertFalse(new CampusLayout(saved, LEVELS, page, locked).canEdit(LEVELS.place(5, 5)));
    }

    @Test
    public void tightUpperBandFlagsHeadroomAndPreservesOpenAtrium() {
        CampusFloors lower = CampusFloors.EMPTY.edit(0, "Assembly", 80, 2);
        CampusLayout tight = concept(lower.edit(1, "Deck", 82, 5));
        assertTrue(tight.low[0] > 0);
        assertEquals(0, tight.low[1]);
        for (Part a : tight.parts) if (a.level == 0 && (a.kind == Kind.WAY || a.kind == Kind.WALK)) assertTrue(a.low);
        CampusLayout clear = concept(lower.edit(1, "Deck", 83, 5));
        assertEquals(0, clear.low[0]);
        assertNull(new CampusCamera(clear, 80, 40).selected);
        assertTrue(concept(CampusFloors.EMPTY.edit(0, "Sky", 254, 2)).low[0] > 0);
    }

    @Test
    public void pickProjectedRoomAfterOrbitPanZoomAndCut() {
        CampusCamera c = new CampusCamera(concept(LEVELS), 80, 0);
        assertEquals(0, c.level);
        assertTrue(c.visible.size() < 900);
        c.mode = Mode.CUT;
        c.project();
        for (Box b : c.visible) assertTrue(b.part.y <= 80);
        c.mode = Mode.SOLO;
        c.project();
        for (int turn = 0; turn < 4; turn++) {
            c.turn = turn;
            c.project();
            int hits = 0;
            for (Box b : c.visible) {
                assertEquals(0, b.part.level);
                if (b.part.room() && c.pick(b.x, b.y - b.height) == b.part) hits++;
            }
            assertTrue(hits > 10);
        }
        Part room = c.selected;
        c.zoom(1);
        c.drag(15, -9);
        c.step(1);
        assertEquals(1, c.level);
        assertNotNull(c.selected);
        assertTrue(c.selected.meets(room.centerX(), room.centerZ(), 1, 1));
        c.focus = true;
        c.panX = c.panY = 0;
        c.project();
        assertEquals(1, c.visible.size());
        assertSame(c.selected, c.pick(CampusCamera.WIDTH / 2, CampusCamera.HEIGHT / 2));
        c.reset();
        assertEquals(0, c.zoom);
        assertNull(c.pick(-1, 20));
        assertNull(c.pick(20, CampusCamera.HEIGHT));
    }

    @Test
    public void optionalWingByteRoundTripsAndOldRevisionCannotUndoIt() {
        NBTTagCompound owner = new NBTTagCompound();
        Survey page = blank();
        CampusPlan legacy = PLAN.attach(page, "Base", LEVELS);
        assertTrue(PLAN.store(owner, legacy));
        CampusFloors changed = LEVELS.swap(0)
            .swap(8);
        assertEquals(129, changed.wings);
        assertEquals(LEVELS.encode().length + 1, changed.encode().length);
        CampusPlan current = legacy.attach(page, "Base", changed);
        assertTrue(legacy.store(owner, current));
        assertFalse(legacy.store(owner, legacy.attach(page, "Base")));
        CampusPlan loaded = CampusPlan.read((NBTTagCompound) owner.copy(), null);
        assertEquals(129, loaded.floors.wings);
        assertArrayEquals(current.encode(), loaded.encode());
        assertNull(CampusFloors.decode(new byte[] { (byte) 128, 1 }));
        assertNull(CampusFloors.decode(new byte[] { (byte) 129 }));
        assertNull(CampusFloors.decode(new byte[] { (byte) 129, 0, 1, 1, 1, 0, 65 }));
        CampusFloors max = CampusFloors.EMPTY;
        for (int i = 0; i < 8; i++) max = max.edit(i, "ABCDEFGHIJK" + i, i * 32, 32);
        max = max.swap(6);
        assertEquals(218, max.encode().length);
        max = max.place(23, 23);
        assertEquals(220, max.encode().length);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeLong(7);
            PlatformBook.writeName(buf, "ABCDEFGHIJKL");
            max.write(buf);
            assertEquals(253, buf.readableBytes());
            assertEquals(32, CampusSync.decode(2, buf).floors.wings);
            buf.readerIndex(0);
            buf.writeByte(0);
            assertNull(CampusSync.decode(2, buf));
        } finally {
            buf.release();
        }
    }
}
