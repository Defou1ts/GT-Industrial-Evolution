package com.gtie.forge;

import static com.gtie.forge.CampusForkTest.FACE;
import static com.gtie.forge.CampusForkTest.GT;
import static com.gtie.forge.CampusForkTest.START;
import static com.gtie.forge.CampusForkTest.first;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFork.Branch;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusPassageSync.Request;
import com.gtie.forge.CampusSpan.Bill;
import com.gtie.forge.CampusSpan.Pad;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusPavingTest {

    private static final int ADDRESS = CampusFork.pack(5, 4) | CampusFork.CONNECTION;

    private static CampusSpan floors() {
        return CampusPaving.design(first(true), 0, Finish.BRICK, ADDRESS);
    }

    private static Bill inspect(CampusSpan span, ToIntFunction<Pos> read) {
        CampusPaving.Scan scan = new CampusPaving.Scan(span);
        for (int i = 0; i < 4; i++) {
            Set<Pos> tick = new HashSet<>();
            Bill b = scan.advance(p -> {
                assertTrue(tick.add(p));
                return p.equals(GT) ? FACE : read.applyAsInt(p);
            });
            assertTrue(tick.contains(GT) && tick.size() <= CampusJourney.LIMIT);
            if (b != null) return b;
        }
        throw new AssertionError("no bill after four checks");
    }

    @Test
    public void bothOrdersGiveTheExactUnionOfHallsAndStreetAndCountOneLanding() {
        CampusJourney j = first(true);
        for (int address : new int[] { ADDRESS, CampusFork.CONNECTION | 4, CampusFork.CONNECTION | 5 })
            for (int side = 0; side < 2; side++) for (Finish finish : Finish.values()) {
                CampusSpan span = CampusPaving.design(j, side, finish, address);
                CampusSpan path = CampusFork.design(j, side, finish, address);
                assertNotNull(span);
                assertEquals(path.pads.size(), span.paving.walk);
                Map<Pos, Cell> expected = new HashMap<>();
                Set<Pos> rooms = new HashSet<>();
                for (CampusJourney door : new CampusJourney[] { j, span.pair.other, span.pair.third }) {
                    if (door == null) continue;
                    Part r = door.street.approach.room;
                    for (int x = 0; x < r.width; x++) for (int z = 0; z < r.depth; z++) {
                        Pos p = new Pos(0, START.west + r.x + x, r.y, START.north + r.z + z);
                        assertTrue(rooms.add(p));
                        expected.put(p, Cell.PAVING);
                    }
                }
                for (Pad pad : path.pads) expected.put(pad.pos, pad.target);
                assertEquals(expected.size(), span.pads.size());
                int seams = 0, landing = 0;
                for (int i = 0; i < span.pads.size(); i++) {
                    Pad pad = span.pads.get(i);
                    if (pad.shared) landing++;
                    if (span.paving.group(i) == Branch.SILLS) seams++;
                    for (boolean east : new boolean[] { false, true }) assertFalse(
                        CampusService.hatch(east, 80)
                            .meets(pad.pos.x - START.west, pad.pos.z - START.north, 1, 1));
                }
                assertEquals(20, landing);
                assertEquals(path.pads.size() + rooms.size() - expected.size(), seams);
                assertTrue(seams > 0);
                for (Branch[] order : new Branch[][] { { Branch.ROUTE, Branch.EXTRA },
                    { Branch.ROOMS, Branch.PATH_ONLY },
                    { Branch.ROUTE, Branch.HALL_ONE, Branch.HALL_TWO, Branch.HALL_THREE } }) {
                    Map<Pos, Cell> billed = new HashMap<>();
                    for (Branch stage : order) {
                        span.branch = stage;
                        for (int sector : span.sectors)
                            for (int i = 0; i < span.pads.size(); i++) if (span.includes(i, sector)) {
                                Pad pad = span.pads.get(i);
                                assertNull(billed.put(pad.pos, pad.target));
                            }
                        if (stage == Branch.ROOMS) assertEquals(rooms, billed.keySet());
                    }
                    assertEquals(expected, billed);
                }
                span.branch = Branch.BEFORE;
                for (int i = 0; i < span.pads.size(); i++) assertEquals(!span.pads.get(i).shared, span.includes(i, -1));
            }
    }

    @Test
    public void staleFloorAndHeadroomOnTheOtherPageInvalidateTheSelectedGap() {
        CampusSpan span = floors();
        assertSame(CampusSpan.RESCAN, span.inspect(p -> { throw new AssertionError(); }));
        CampusPaving.Scan scan = new CampusPaving.Scan(span);
        assertSame(CampusSpan.RESCAN, scan.advance(p -> 0));
        span.branch = Branch.HALL_THREE;
        span.bill = inspect(span, p -> 0);
        assertSame(State.CLEAR, span.bill.state);
        Bill prior = span.bill;
        int at = span.next(-1, -1);
        Pad chosen = span.pads.get(at);
        int sector = chosen.sector;
        assertTrue(span.approved(prior, sector));
        Pos remote = span.pads.get(span.paving.walk).pos;
        Pos beam = span.pads.get(0)
            .at(2);
        for (Pos pos : new Pos[] { remote, beam })
            for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE, Cell.BLOCK }) {
                span.bill = inspect(span, p -> p.equals(pos) ? cell.ordinal() : 0);
                assertSame(cell == Cell.BLOCK ? State.BLOCKED : State.GAP, span.bill.state);
                assertFalse(span.approved(prior, sector));
            }
        span.bill = inspect(span, p -> p.equals(remote) ? Cell.EARTH.ordinal() : 0);
        assertFalse(span.approved(prior, sector));
        assertFalse(span.bill.missing(span.paving.walk));
        for (int change = 1; change < 4; change++) {
            CampusPaving.Scan check = new CampusPaving.Scan(span);
            Pos seam = null;
            for (int i = 0; i < span.paving.walk; i++)
                if (span.paving.group(i) == Branch.SILLS) seam = span.pads.get(i).pos;
            assertNotNull(seam);
            Pos changed = change == 1 ? seam : change == 2 ? remote : span.pads.get(0).pos;
            for (int k = 0; k < change; k++) assertNull(check.advance(p -> p.equals(GT) ? FACE : 0));
            assertSame(
                CampusSpan.RESCAN,
                check.advance(p -> p.equals(GT) ? FACE : p.equals(changed) ? Cell.PAVING.ordinal() : 0));
        }
        span.bill = prior;
        CampusSpan.Guide guide = new CampusSpan.Guide(span, sector, at);
        assertTrue(guide.gaps.get(at));
        assertTrue(guide.gaps.cardinality() <= 256);
        for (int i = 0; i < span.pads.size(); i++) assertEquals(span.includes(i, sector), guide.gaps.get(i));
        assertTrue(guide.refresh(p -> p.equals(chosen.pos) ? Cell.PAVING : Cell.AIR, true));
        assertFalse(guide.gaps.get(at));
        assertFalse(
            guide.refresh(p -> p.equals(remote) ? Cell.EARTH : p.equals(chosen.pos) ? Cell.PAVING : Cell.AIR, true));
        assertFalse(guide.refresh(p -> p.equals(beam) ? Cell.BLOCK : Cell.AIR));
    }

    @Test
    public void packedSurveyAndPersonalReturnAddressRejectDamagedOrUnrelatedData() {
        CampusSpan span = floors();
        span.branch = Branch.HALL_THREE;
        span.bill = inspect(
            span,
            p -> p.x % 3 == 0 ? Cell.AIR.ordinal()
                : p.y == 80 ? (p.z % 2 == 0 ? Cell.EARTH : Cell.PAVING).ordinal() : 0);
        assertSame(State.CLEAR, span.bill.state);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            span.bill.write(buf);
            assertTrue(buf.readableBytes() <= 542);
            assertTrue(span.bill.same(span.read(buf)));
            buf.readerIndex(0);
            buf.setByte(1 + span.paving.walk, 255);
            assertSame(CampusSpan.RESCAN, span.read(buf));
            buf.readerIndex(0);
            buf.writerIndex(buf.writerIndex() - 1);
            assertSame(CampusSpan.RESCAN, span.read(buf));
            buf.clear();
            CampusPlan plan = span.journey.street.layout.plan;
            int at = span.next(-1, -1);
            assertTrue(at >= 0);
            CampusJointPin pin = CampusJointPin.floor(span, at);
            NBTTagCompound owner = new NBTTagCompound();
            assertTrue(START.store(owner, plan));
            assertTrue(pin.remember(plan, owner));
            pin = CampusJointPin.read(plan, owner);
            pin.write(buf);
            assertEquals(44, buf.readableBytes());
            int[] words = CampusJointPin.readWords(buf);
            assertSame(Branch.HALL_THREE, pin.paving);
            assertEquals(at, pin.pavingIndex(span));
            span.branch = Branch.HALL_ONE;
            assertEquals(-1, pin.pavingIndex(span));
            assertNull(CampusJointPin.floor(span, at));
            for (int bad : new int[] { Integer.MAX_VALUE, 0x10000 | 5,
                0x10000 | ADDRESS | (Branch.LINK.ordinal() << 8) }) {
                words[7] = bad;
                assertNull(CampusJointPin.decode(plan, words));
            }
        } finally {
            buf.release();
        }
    }

    private static Request packet(int action, int partner, Branch branch, int sector, int point, int delta) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        boolean show = action != CampusPassageSync.PAVING;
        try {
            buf.writeByte(partner);
            if (show) {
                buf.writeByte(branch.ordinal());
                if (action == CampusPassageSync.PIN_PAVING) buf.writeShort(point);
                buf.writeByte(sector);
            }
            buf.writeByte(0);
            buf.writeLong(5);
            buf.writeInt(show ? 2 : 1);
            buf.writeInt(7);
            buf.writeByte(30);
            buf.writeByte(0);
            buf.writeShort(1);
            buf.writeByte(0);
            buf.writeInt(show ? 1 : 0);
            if (delta < 0) buf.writerIndex(buf.writerIndex() - 1);
            if (delta > 0) buf.writeByte(0);
            return CampusPassageSync.decode(action, buf);
        } finally {
            buf.release();
        }
    }

    @Test
    public void scopeAndPermissionAreDistinctFromOldStreetChecks() {
        int quote = CampusPassageSync.PAVING, show = CampusPassageSync.SHOW_PAVING, pin = CampusPassageSync.PIN_PAVING;
        Request prior = packet(quote, ADDRESS, Branch.ALL, 0, 0, 0);
        assertTrue(prior.paving && prior.street && !prior.joint);
        for (int id : new int[] { quote, show, pin }) {
            for (int delta : new int[] { -1, 1 }) assertNull(packet(id, ADDRESS, Branch.ALL, 76, 0, delta));
            assertNull(packet(id, 5, Branch.ALL, 76, 0, 0));
            if (id == quote) continue;
            assertNull(packet(id, ADDRESS, Branch.ALL, -1, 0, 0));
            assertNull(packet(id, ADDRESS, Branch.ALL, 81, 0, 0));
            assertNull(packet(id, CampusFork.CONNECTION | 5, Branch.HALL_THREE, 76, 0, 0));
            for (Branch b : Branch.values()) {
                Request req = packet(id, ADDRESS, b, 67, 355, 0);
                if (b != Branch.ALL && b != Branch.BEFORE && b.ordinal() < Branch.PATH_ONLY.ordinal()) {
                    assertNull(req);
                    continue;
                }
                assertEquals(id == pin ? 355 : -1, req.point);
                assertTrue(req.matches(prior));
                assertEquals(67, req.sector);
                assertFalse(req.matches(packet(quote, CampusFork.CONNECTION | 5, Branch.ALL, 0, 0, 0)));
                prior.paving = false;
                assertFalse(req.matches(prior));
                prior.paving = true;
            }
        }
        assertNull(packet(pin, ADDRESS, Branch.HALL_ONE, 67, 1141, 0));
    }

    @Test
    public void selectedWorkshopGapIsVisibleInTheEyeView() {
        CampusSpan span = floors();
        span.bill = inspect(span, p -> 0);
        ServiceScene scene = new ServiceScene(span.journey.street);
        GalleryRenderer renderer = new GalleryRenderer(scene);
        int[] pixels = new int[GalleryRenderer.W * GalleryRenderer.H];
        for (Branch hall : CampusPaving.HALLS) {
            span.branch = hall;
            int at = span.next(-1, -1);
            assertTrue(at >= span.paving.walk);
            for (int n = 0; n < 5; n++) {
                scene.crossing(span, at);
                renderer.paint(pixels, scene.x, scene.z, scene.heading);
                boolean visible = false;
                for (int y = 48; y < 210; y++) for (int x = 0; x < GalleryRenderer.W; x++)
                    if ((pixels[y * GalleryRenderer.W + x] & 0xffffff) == JointScene.PLACEMENT) visible = true;
                assertTrue("green tile " + at, visible);
                at = span.next(-1, at + 22);
            }
        }
    }

    @Test
    public void hallCardCountsOnlyUnpaidFloorInEverySectorIncludingTheLastOne() {
        CampusSpan span = floors();
        span.branch = Branch.HALL_THREE;
        span.bill = inspect(span, p -> p.x % 3 == 0 && p.y == 80 ? Cell.PAVING.ordinal() : 0);
        CampusPaving.Sections list = new CampusPaving.Sections(span);
        Set<Integer> visible = new HashSet<>();
        int all = 0;
        for (int sector : span.sectors) {
            int needed = 0;
            boolean has = false;
            for (int i = 0; i < span.pads.size(); i++) if (span.includes(i, sector)) {
                has = true;
                if (span.bill.missing(i)) needed++;
            }
            if (!has) continue;
            assertEquals(needed, list.gaps[sector]);
            for (int r = 0; r < 4; r++) visible.add(list.at(r, sector));
            assertTrue(visible.contains(sector));
            all += needed;
        }
        assertTrue(list.gaps[67] > 0 && list.gaps[76] > 0);
        assertTrue(all > list.gaps[67] + list.gaps[76]);
        assertEquals(-1, list.at(4, -1));
    }
}
