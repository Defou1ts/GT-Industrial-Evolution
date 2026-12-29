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
        return inspect(span, read, FACE);
    }

    private static Bill inspect(CampusSpan span, ToIntFunction<Pos> read, int face) {
        CampusPaving.Scan scan = new CampusPaving.Scan(span);
        int pages = span.rim == null ? 2 : span.rim.group.pages() + 2;
        for (int i = 0; i < 2 * pages; i++) {
            Set<Pos> tick = new HashSet<>();
            Bill b = scan.advance(p -> {
                assertTrue(tick.add(p));
                return p.equals(GT) ? face : read.applyAsInt(p);
            });
            assertTrue(tick.contains(GT) && tick.size() <= CampusJourney.LIMIT);
            if (b != null) return b;
        }
        throw new AssertionError("no bill after two passes");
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
        return packet(action, partner, branch, sector, point, delta, 0);
    }

    private static Request packet(int action, int partner, Branch branch, int sector, int point, int delta, int layer) {
        return packet(action, partner, branch, sector, point, delta, layer, 0);
    }

    private static Request packet(int action, int partner, Branch branch, int sector, int point, int delta, int layer,
        int mask) {
        return packet(action, partner, branch, sector, point, delta, layer, mask, 0, 0);
    }

    private static Request packet(int action, int partner, Branch branch, int sector, int point, int delta, int layer,
        int mask, int pad, int phase) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        boolean scan = action == CampusPassageSync.SCAN_ME_A || action == CampusPassageSync.SCAN_ME_B;
        boolean show = !scan && action != CampusPassageSync.PAVING
            && action != CampusPassageSync.RIM
            && action != CampusPassageSync.HALLS
            && action != CampusPassageSync.LINK
            && action != CampusPassageSync.HALL_ME
            && action != CampusPassageSync.POWER
            && action != CampusPassageSync.RESUME_LINK;
        boolean link = action >= CampusPassageSync.LINK;
        boolean rim = action >= CampusPassageSync.RIM;
        try {
            boolean pinMe = action == CampusPassageSync.PIN_ME_A || action == CampusPassageSync.PIN_ME_B;
            if (pinMe || scan) {
                buf.writeByte(phase);
                buf.writeShort(pad);
            }
            if (action >= CampusPassageSync.HALL_ME) {
                buf.writeShort(pinMe || scan ? 0 : pad);
                buf.writeByte(sector);
            }
            if (action == CampusPassageSync.PIN_POWER_A || action == CampusPassageSync.PIN_POWER_B) {
                buf.writeByte(sector);
                buf.writeByte(phase);
                buf.writeShort(pad);
            }
            if (action >= CampusPassageSync.POWER) {
                buf.writeShort(0);
                buf.writeShort(0);
                buf.writeByte(point);
            }
            buf.writeByte(partner);
            if (show || rim) buf.writeByte(branch.ordinal());
            if (rim) buf.writeByte(layer);
            if (action >= CampusPassageSync.HALLS) buf.writeByte(mask);
            if (action == CampusPassageSync.PIN_LINK || action == CampusPassageSync.RESUME_LINK) {
                buf.writeShort(point);
                buf.writeShort(sector);
            }
            if (show && !link) {
                if (action == CampusPassageSync.PIN_PAVING || action == CampusPassageSync.PIN_RIM
                    || action == CampusPassageSync.PIN_HALLS) buf.writeShort(point);
                buf.writeByte(sector);
            }
            buf.writeByte(link ? 8 : 0);
            buf.writeLong(5);
            buf.writeInt(show ? 2 : 1);
            buf.writeInt(scan ? 1 : 7);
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
                if (b == Branch.HALL_FOUR
                    || b != Branch.ALL && b != Branch.BEFORE && b.ordinal() < Branch.PATH_ONLY.ordinal()) {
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
        for (Branch hall : java.util.Arrays.copyOf(CampusPaving.HALLS, 3)) {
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

    private static CampusSpan shell(Branch hall, int side) {
        CampusSpan span = CampusRim.design(first(true), side, Finish.BRICK, ADDRESS, hall, 1);
        assertNotNull("hall " + hall + " side " + side, span);
        return span;
    }

    @Test
    public void everyCourseOwnsEachBlockOnceAndKeepsTheDoorAndHatchesOpen() {
        for (Branch hall : java.util.Arrays.copyOf(CampusPaving.HALLS, 3)) for (int side = 0; side <= 1; side++) {
            CampusSpan span = shell(hall, side);
            CampusRim rim = span.rim;
            Part r = rim.room;
            CampusFacade front = CampusFloorBill.facade(span.journey.street.layout, r);
            Map<Pos, Cell> expected = new HashMap<>(), billed = new HashMap<>();
            CampusShell shell = new CampusShell(front);
            for (int y = 1; y < r.height; y++) shell.walls(r.y + y, expected::put);
            if (r.height >= 4) shell.roof(expected::put);
            Set<Pos> all = new HashSet<>();
            for (Pad pad : span.pads) assertTrue(all.add(pad.pos));
            assertEquals(expected.size() + rim.start, all.size());
            span.bill = inspect(span, p -> 0);
            assertSame(State.CLEAR, span.bill.state);
            for (int layer = rim.layers; layer > 0; layer--) {
                rim.layer = layer;
                assertTrue(span.next(-1, -1) >= rim.start);
                for (int sector : span.sectors)
                    for (int i = 0; i < span.pads.size(); i++) if (span.includes(i, sector)) {
                        Pad pad = span.pads.get(i);
                        assertEquals(rim.y(), pad.pos.y);
                        assertNull(billed.put(pad.pos, pad.target));
                        for (boolean east : new boolean[] { false, true }) assertFalse(
                            CampusService.hatch(east, r.y)
                                .meets(pad.pos.x - START.west, pad.pos.z - START.north, 1, 1));
                    }
            }
            assertEquals(expected, billed);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 0; dz++) for (int dy = 1; dy <= 2; dy++)
                assertFalse(all.contains(new Pos(0, front.x + dx, r.y + dy, front.z + front.door + dz)));
            span.bill = inspect(
                span,
                p -> expected.getOrDefault(p, Cell.AIR)
                    .ordinal());
            assertSame(State.CLEAR, span.bill.state);
            for (int i = 0; i < span.pads.size(); i++) assertEquals(i < rim.start, span.bill.missing(i));
        }
    }

    @Test
    public void rejectMissingPermissionsChangedSupportTheWrongFinishOrABeamOnAnotherPage() {
        CampusSpan span = shell(Branch.HALL_THREE, 0);
        Pad wall = span.pads.get(span.rim.start);
        Pos base = wall.at(-1);
        CampusPaving.Scan scan = new CampusPaving.Scan(span);
        assertNull(scan.advance(p -> p.equals(GT) ? FACE : 0));
        assertSame(
            CampusSpan.RESCAN,
            scan.advance(p -> p.equals(GT) ? FACE : p.equals(base) ? Cell.PAVING.ordinal() : 0));
        for (Cell c : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE, Cell.BLOCK, Cell.EARTH }) {
            assertSame(
                c == Cell.BLOCK || c == Cell.EARTH ? State.BLOCKED : State.GAP,
                inspect(span, p -> p.equals(wall.pos) ? c.ordinal() : 0).state);
        }
        Pos beam = span.pads.get(0)
            .at(2);
        Bill first = inspect(span, p -> 0);
        span.bill = inspect(span, p -> p.equals(beam) ? Cell.BLOCK.ordinal() : 0);
        assertFalse(span.approved(first, wall.sector));
        span.bill = inspect(span, p -> p.equals(base) ? Cell.PAVING.ordinal() : 0);
        assertFalse(span.approved(first, wall.sector));
        CampusSpan.Guide guide = new CampusSpan.Guide(span, wall.sector, span.rim.start);
        for (int i = 0; i < span.pads.size(); i++) assertEquals(span.includes(i, wall.sector), guide.gaps.get(i));
        for (int page = 0; page < guide.pages(); page++) {
            Set<Pos> tick = new HashSet<>();
            assertTrue(guide.refreshPage(p -> {
                assertTrue(tick.add(p));
                return p.equals(base) ? Cell.PAVING : Cell.AIR;
            }, page));
            assertTrue(tick.size() <= CampusJourney.LIMIT);
        }
        assertEquals(base, span.pads.get(guide.contact(guide.start)).pos);
        assertTrue(guide.refreshPage(p -> p.equals(wall.pos) ? wall.target : Cell.AIR, 2));
        assertFalse(guide.gaps.get(guide.start));
        assertFalse(guide.refreshPage(p -> p.equals(beam) ? Cell.BLOCK : p.equals(base) ? Cell.PAVING : Cell.AIR, 0));
        assertFalse(guide.refreshPage(p -> Cell.AIR, 2));
    }

    @Test
    public void rowAndRoofAreSeparateAddressesEvenAtTheSameWorldHeight() {
        CampusSpan span = shell(Branch.HALL_ONE, 0);
        CampusPlan plan = span.journey.street.layout.plan;
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(START.store(owner, plan));
        Pad paid = span.pads.get(span.rim.start);
        span.bill = inspect(span, p -> p.equals(paid.pos) ? paid.target.ordinal() : 0);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            span.bill.write(buf);
            assertTrue(buf.readableBytes() <= 1212);
            assertTrue(span.bill.same(span.read(buf)));
            int offset = span.rim.start - span.paving.walk;
            buf.readerIndex(0);
            buf.setByte(1 + span.paving.walk + offset / 4, 2 << (2 * (offset % 4)));
            assertSame(CampusSpan.RESCAN, span.read(buf));
            for (int row = 1; row <= span.rim.layers; row++) {
                span.rim.layer = row;
                int at = span.next(-1, -1);
                CampusJointPin pin = CampusJointPin.floor(span, at);
                assertNotNull(pin);
                assertTrue(pin.remember(plan, owner));
                pin = CampusJointPin.read(plan, owner);
                assertEquals(row, pin.layer);
                assertEquals(at, pin.pavingIndex(span));
                assertEquals(-1, pin.pavingIndex(floors()));
                buf.clear();
                pin.write(buf);
                assertEquals(44, buf.readableBytes());
                int[] words = CampusJointPin.readWords(buf);
                words[7] += 65536;
                assertNull(CampusJointPin.decode(plan, words));
                span.rim.layer = span.rim.step(1);
                assertEquals(-1, pin.pavingIndex(span));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void groupPacketsRequireTheExactQuotedSetButAllowSwitchingWithinIt() {
        int quote = CampusPassageSync.HALLS, show = CampusPassageSync.SHOW_HALLS, pin = CampusPassageSync.PIN_HALLS;
        Branch hall = Branch.HALL_THREE;
        Request prior = packet(quote, ADDRESS, hall, 0, 0, 0, 1, 5);
        assertEquals(5, prior.mask);
        for (int action : new int[] { quote, show, pin }) {
            for (int delta : new int[] { -1, 1 }) assertNull(packet(action, ADDRESS, hall, 67, 400, delta, 1, 5));
            for (int bad : new int[] { 0, 1, 2, 3, 4, 8, 13, 255 })
                assertNull(packet(action, ADDRESS, hall, 67, 400, 0, 1, bad));
            assertNull(packet(action, CampusFork.CONNECTION | 5, Branch.HALL_ONE, 67, 400, 0, 1, 5));
            assertNotNull(packet(action, CampusFork.CONNECTION | 5, Branch.HALL_ONE, 67, 400, 0, 1, 3));
            assertNull(packet(action, ADDRESS, Branch.ROOMS, 67, 400, 0, 1, 7));
            if (action == quote) continue;
            Request switched = packet(action, ADDRESS, Branch.HALL_ONE, 67, 400, 0, 2, 5);
            assertTrue(switched.matches(prior));
            assertFalse(switched.matches(packet(quote, ADDRESS, hall, 0, 0, 0, 1, 7)));
            assertFalse(switched.matches(packet(CampusPassageSync.RIM, ADDRESS, Branch.HALL_ONE, 0, 0, 0, 1)));
        }
        assertNull(packet(pin, ADDRESS, hall, 67, 65535, 0, 1, 7));
    }

    @Test
    public void galleryOnlyAcceptsWholeRoutesBoundToTheSameGroup() {
        int link = CampusPassageSync.LINK, show = CampusPassageSync.SHOW_LINK;
        Branch hall = Branch.HALL_THREE;
        Request prior = packet(link, ADDRESS, hall, 0, 0, 0, 1, 5);
        assertTrue(prior.joint && prior.whole && prior.paving && prior.street);
        Request guide = packet(show, ADDRESS, hall, 0, 0, 0, 1, 5);
        assertTrue(guide.matches(prior));
        assertFalse(guide.matches(packet(link, ADDRESS, hall, 0, 0, 0, 1, 7)));
        assertFalse(guide.matches(packet(link, ADDRESS, hall, 0, 0, 0, 2, 5)));
        assertFalse(guide.matches(packet(link, ADDRESS, Branch.HALL_ONE, 0, 0, 0, 1, 5)));
        assertFalse(guide.matches(packet(CampusPassageSync.HALLS, ADDRESS, hall, 0, 0, 0, 1, 5)));
        int pin = CampusPassageSync.PIN_LINK, resume = CampusPassageSync.RESUME_LINK;
        Request save = packet(pin, ADDRESS, hall, 517, 101, 0, 1, 5);
        assertTrue(save.matches(prior) && !save.resume);
        Request saved = packet(resume, ADDRESS, hall, 517, 101, 0, 1, 5);
        assertTrue(saved.resume && saved.point == 101 && saved.wallPoint == 517 && saved.prior == 0);
        assertNull(packet(pin, ADDRESS, hall, 65535, 101, 0, 1, 5));
        assertNull(packet(resume, ADDRESS, hall, 517, 65535, 0, 1, 5));
        for (int action : new int[] { link, show, pin, resume }) {
            for (int delta : new int[] { -1, 1 }) assertNull(packet(action, ADDRESS, hall, 0, 0, delta, 1, 5));
            for (int mask : new int[] { 0, 1, 3, 4, 8, 255 })
                assertNull(packet(action, ADDRESS, hall, 0, 0, 0, 1, mask));
            assertNull(packet(action, ADDRESS, hall, 0, 0, 0, 0, 5));
        }
    }

    private static Request glass(int action, int address, int flags) {
        return packet(action, address, Branch.HALL_FOUR, flags, 5, 0, 1, 15);
    }

    private static void checkGlass(CampusJoint link, CampusFeed mv, int address, Pos drive, ToIntFunction<Pos> read) {
        int quote = CampusPassageSync.HALL_ME, guide = CampusPassageSync.SHOW_ME_A;
        assertNull(glass(quote, address, 32));
        assertNull(packet(quote, address, Branch.HALL_FOUR, 20, 5, 0, 1, 15, 1024, 0));
        for (int delta : new int[] { -1, 1 }) assertNull(packet(quote, address, Branch.HALL_FOUR, 20, 5, delta, 1, 15));
        Request price = glass(quote, address, 20);
        assertNotNull(price);
        assertEquals(0, CampusHallCable.next(link.span.journey.street, -1));
        CampusFeed line = price.glass.resolve(link);
        assertNotNull(line);
        assertEquals(drive, line.service.position(line.target));
        assertEquals(5, line.room.number);
        Set<Pos> visited = new HashSet<>();
        Pos head = new Pos(0, drive.x, drive.y + 1, drive.z);
        Pos installed = new Pos(0, START.west + 63, line.service.floor - 4, START.north + 128);
        Pos deniedAtSeam = new Pos(0, installed.x + 1, installed.y, installed.z);
        ToIntFunction<Pos> paid = p -> p.equals(installed)
            ? CampusFeed.GLASS + GalleryCopper.bit(net.minecraftforge.common.util.ForgeDirection.EAST)
            : p.equals(head) ? CampusFeed.GLASS + GalleryCopper.bit(net.minecraftforge.common.util.ForgeDirection.DOWN)
                : read.applyAsInt(p);
        price.reviewPower(link, null, paid);
        assertNull(price.jointReport);
        price.reviewMe(null, p -> {
            assertTrue(visited.add(p));
            return paid.applyAsInt(p);
        });
        assertTrue(visited.size() <= 256);
        assertSame(link.report, price.jointReport);
        CampusFeed.Bill a = price.meBills[0];
        assertEquals("index " + a.index, CampusFeed.State.CLEAR, a.state);
        assertEquals(2, a.installed);
        assertEquals(0, a.repairs);
        assertEquals(head, line.west.cells.get(line.west.cells.size() - 1));
        PacketBuffer out = new PacketBuffer(Unpooled.buffer());
        try {
            CampusPowerStage.writeBills(out, price.meBills);
            assertTrue(CampusPowerStage.readPair(out, line));
            assertEquals(line.west.cells.size() - 2, line.sheet().total.needed[0]);
            java.util.Set<Integer> order = new java.util.LinkedHashSet<>();
            CampusPlan map = line.service.layout.plan;
            for (Pos p : line.west.cells) order.add(map.sector(p.x, p.z));
            assertEquals(new java.util.ArrayList<>(order), line.sheet().order);
            assertEquals(1, line.sheet().sectors[map.sector(installed.x, installed.z)].installed[0]);
            assertEquals(1, line.sheet().sectors[map.sector(head.x, head.z)].installed[0]);
            CampusWiring wire = CampusWiring.snapshot(map, line);
            assertNotNull(wire);
            assertNull(CampusWiring.snapshot(START, line));
            assertEquals(order.size(), wire.count);
            int index = 0;
            for (int sector : order) {
                assertEquals(sector, wire.order[index++]);
                assertEquals(line.sheet().sectors[sector].needed[0], wire.needed[sector]);
                assertEquals(line.sheet().sectors[sector].installed[0], wire.installed[sector]);
                int first = wire.nextGap(sector, -1);
                int next = first;
                Set<Integer> picks = new HashSet<>();
                for (int n = 0; n < wire.needed[sector]; n++) {
                    assertTrue(picks.add(next));
                    assertTrue(wire.missing(next));
                    Pos p = wire.cells[next];
                    assertEquals(sector, map.sector(p.x, p.z));
                    next = wire.nextGap(sector, next);
                }
                assertEquals(first, next);
            }
            for (int i = 0; i < wire.cells.length; i++) {
                Pos p = wire.cells[i];
                assertEquals(i, wire.index(map.sector(p.x, p.z), p.y, (p.x & 15) + 16 * (p.z & 15)));
                assertEquals(!p.equals(head) && !p.equals(installed), wire.missing(i));
            }
            assertEquals(-1, wire.index(49, head.y, 256));
            assertEquals(-1, wire.index(49, head.y, -1));
            assertEquals(-1, wire.nextGap(0, -1));
            CampusRunSheet installedSheet = line.sheet();
            Request empty = glass(quote, address, 20);
            empty.reviewPower(link, null, read);
            empty.reviewMe(null, read);
            CampusPowerStage.writeBills(out, empty.meBills);
            assertTrue(CampusPowerStage.readPair(out, line));
            CampusRunSheet bare = line.sheet();
            assertFalse(wire.missing(wire.cells.length - 1));
            assertTrue(
                CampusWiring.snapshot(map, line)
                    .missing(wire.cells.length - 1));
            int count = line.west.cells.size();
            assertEquals(count + ">" + (count - 2), installedSheet.balance(bare, -1));
            assertEquals((count - 2) + ">" + count, bare.balance(installedSheet, -1));
            int end = map.sector(head.x, head.z);
            assertEquals(
                bare.sectors[end].needed[0] + ">" + installedSheet.sectors[end].needed[0],
                installedSheet.balance(bare, end));
            assertEquals(Integer.toString(count), bare.balance(null, -1));
            CampusPowerStage.writeBills(out, price.meBills);
            assertTrue(CampusPowerStage.readPair(out, line));
            Request show = glass(guide, address, 20);
            show.reviewPower(link, price, paid);
            show.reviewMe(price, paid);
            assertNotNull(show.approvedMe);
            show.writeGuide(out);
            CampusProjection route = CampusProjection.read(line, false, out);
            assertNotNull(route);
            assertSame(CampusFeed.Material.ME, route.material);
            assertEquals(line.west.cells, route.path);
            assertEquals(line.west.cells.size() - 2, route.missing);
            int seam = route.nextSeam(-1, CampusProjection.Phase.ALL);
            assertTrue(seam > 0);
            Pos border = route.path.get(seam);
            assertEquals(installed, route.path.get(seam - 1));
            assertEquals(deniedAtSeam, border);
            assertTrue(route.mask(seam - 1) >= 0);
            int at = line.service.layout.plan.sector(border.x, border.z);
            assertTrue(line.focusGap(at, CampusProjection.Phase.ALL));
            show.writeGuide(out);
            CampusProjection scoped = CampusProjection.read(line, false, out, at);
            assertEquals(line.sectorNeed(), scoped.missing);
            assertFalse(scoped.gap(seam - 1, CampusProjection.Phase.ALL));
            assertTrue(scoped.gap(seam, CampusProjection.Phase.ALL));
            Request altered = glass(guide, address, 20);
            altered.reviewPower(link, price, read);
            altered.reviewMe(price, read);
            assertNull(altered.approvedMe);
            altered.writeGuide(out);
            assertEquals(1, out.readableBytes());
            assertNull(CampusProjection.read(line, false, out, at));
            assertEquals(CampusProjection.Refusal.CHANGED, CampusProjection.Refusal.read(out));
        } finally {
            out.release();
        }
        for (int changed : new int[] { 21, 16, 28, 4 }) assertFalse(glass(guide, address, changed).matches(price));
        for (Pos changed : new Pos[] { head, drive, deniedAtSeam, mv.east.cells.get(0), line.west.spare.get(0) }) {
            Request stale = glass(guide, address, 20);
            ToIntFunction<Pos> denied = p -> p.equals(changed) ? Cell.UNKNOWN.ordinal() : paid.applyAsInt(p);
            stale.reviewPower(link, price, denied);
            stale.reviewMe(price, denied);
            assertNull(stale.approvedMe);
        }
        checkGlassStops(link, mv, price, address, paid);
        Pos bottom = new Pos(0, drive.x, drive.y - 1, drive.z);
        CampusFeed.Bill[] blocked = glass(quote, address, 16).glass
            .inspect(link, mv, p -> p.equals(bottom) ? Cell.EARTH.ordinal() : read.applyAsInt(p));
        assertSame(CampusFeed.State.BLOCKED, blocked[0].state);
        int crossing = 7;
        Pos occupied = line.west.cells.get(crossing);
        for (java.util.List<Pos> lane : java.util.Arrays.asList(mv.east.cells, mv.east.spare)) {
            lane.add(occupied);
            CampusFeed.Bill clash = price.glass.inspect(link, mv, paid)[0];
            assertEquals(CampusFeed.State.RESERVED, clash.state);
            assertEquals(crossing, clash.index);
            lane.remove(lane.size() - 1);
        }
        Set<Integer> rooms = new HashSet<>();
        for (int n = 0; n < 4; n++) {
            CampusFeed other = glass(quote, address, 28 + n).glass.resolve(link);
            assertTrue(rooms.add(other.room.number));
            assertTrue(other.shaftSamples() <= 256);
            for (CampusFeed.Branch path : new CampusFeed.Branch[] { other.west, other.east }) {
                Pos prev = null;
                for (Pos p : path.cells) {
                    if (prev != null)
                        assertEquals(1, Math.abs(p.x - prev.x) + Math.abs(p.y - prev.y) + Math.abs(p.z - prev.z));
                    prev = p;
                }
                assertEquals(head, prev);
            }
        }
    }

    private static void checkGlassStops(CampusJoint link, CampusFeed mv, Request price, int address,
        ToIntFunction<Pos> read) {
        CampusFeed line = price.glass.resolve(link);
        for (boolean spare : new boolean[] { false, true }) {
            Pos stop = spare ? line.west.spare.get(0) : line.west.cells.get(4);
            for (Cell cell : new Cell[] { Cell.BLOCK, Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED }) {
                ToIntFunction<Pos> changed = p -> p.equals(stop) ? cell.ordinal() : read.applyAsInt(p);
                Request blocked = glass(CampusPassageSync.HALL_ME, address, 20);
                blocked.reviewPower(link, null, changed);
                blocked.reviewMe(null, changed);
                PacketBuffer reply = new PacketBuffer(Unpooled.buffer());
                try {
                    CampusPowerStage.writeBills(reply, blocked.meBills);
                    assertTrue(CampusPowerStage.readPair(reply, line));
                    CampusFeed.Bill bill = line.bills[0];
                    if (cell == Cell.BLOCK) {
                        assertEquals(spare ? CampusFeed.State.SPARE : CampusFeed.State.BLOCKED, bill.state);
                        assertEquals(stop, bill.obstruction(line.west));
                    } else {
                        assertEquals(CampusFeed.State.GAP, bill.state);
                        assertNull(bill.obstruction(line.west));
                    }
                    assertNull(line.sheet());
                    assertNull(CampusWiring.snapshot(line.service.layout.plan, line));
                    Request show = glass(CampusPassageSync.SHOW_ME_A, address, 20);
                    show.reviewPower(link, price, changed);
                    show.reviewMe(price, changed);
                    assertNull(show.approvedMe);
                    show.writeGuide(reply);
                    assertEquals(cell == Cell.BLOCK ? 1 : 0, reply.readableBytes());
                    CampusProjection.Refusal expected = cell != Cell.BLOCK ? CampusProjection.Refusal.UNVERIFIED
                        : spare ? CampusProjection.Refusal.SPARE : CampusProjection.Refusal.BLOCKED;
                    assertEquals(expected, CampusProjection.Refusal.read(reply));
                    assertFalse(reply.isReadable());
                } finally {
                    reply.release();
                }
            }
        }
        assertNull(CampusMePin.cursor(link, mv, line, false, -1));
    }

    @Test
    public void refusalNeverEncodesAPositionOrAValidCableMask() {
        PacketBuffer out = new PacketBuffer(Unpooled.buffer());
        try {
            for (CampusProjection.Refusal reason : CampusProjection.Refusal.values()) {
                reason.write(out);
                if (reason != CampusProjection.Refusal.UNVERIFIED) {
                    assertEquals(1, out.readableBytes());
                    assertTrue(out.getUnsignedByte(out.readerIndex()) > 64);
                }
                assertEquals(reason, CampusProjection.Refusal.read(out));
            }
            for (int unexpected : new int[] { 0, 1, 64, 127, 133, 255 }) {
                out.writeByte(unexpected);
                assertEquals(CampusProjection.Refusal.UNVERIFIED, CampusProjection.Refusal.read(out));
            }
            CampusProjection.Refusal.SPARE.write(out);
            out.writeByte(0);
            assertEquals(CampusProjection.Refusal.UNVERIFIED, CampusProjection.Refusal.read(out));
        } finally {
            out.release();
        }
    }

    private static void checkGlassCursors(CampusJoint link, CampusFeed mv, CampusFeed line) {
        CampusPlan plan = line.service.layout.plan;
        for (boolean second : new boolean[] { false, true }) {
            CampusFeed.Branch b = second ? line.east : line.west;
            Pos end = b.cells.get(b.cells.size() - 1);
            int sector = plan.sector(end.x, end.z);
            CampusMePin cursor = CampusMePin.cursor(link, mv, line, second, sector);
            assertNotNull(cursor);
            assertEquals(second ? "B" : "A", cursor.bend());
            assertEquals(line.room.number, cursor.roomNumber());
            assertEquals(sector, cursor.address.sector);
            CampusJoint reopened = cursor.address.reopen(line.service);
            CampusFeed power = CampusPowerStage.reopen(reopened, cursor.address.trace);
            CampusFeed retry = cursor.reopen(reopened, power);
            assertEquals(second, retry.focusEast);
            assertTrue(retry.hallCable.same(line.hallCable));
            assertNull(retry.sheet());
            assertNull(CampusMePin.cursor(link, mv, line, second, 0));
        }
    }

    private static void checkGlassPin(CampusJoint link, int address, Pos drive, ToIntFunction<Pos> read,
        NBTTagCompound owner, int pad) {
        CampusService street = link.span.journey.street;
        CampusPlan plan = street.layout.plan;
        int scan = CampusPassageSync.SCAN_ME_A;
        for (int delta : new int[] { -1, 1 })
            assertNull(packet(scan, address, Branch.HALL_FOUR, 20, 5, delta, 1, 15, pad, 49));
        for (int scope : new int[] { -2, 81 })
            assertNull(packet(scan, address, Branch.HALL_FOUR, 20, 5, 0, 1, 15, pad, scope));
        assertNull(packet(scan, address, Branch.HALL_FOUR, 20, 5, 0, 1, 15, 65535, 49));
        Request refresh = packet(scan, address, Branch.HALL_FOUR, 20, 5, 0, 1, 15, pad, 49);
        assertEquals(0, refresh.prior);
        assertEquals(-1, refresh.meChoice);
        assertEquals(-1, refresh.powerSector);
        Survey page = street.layout.page;
        assertNull(refresh.returnTarget(START, page, SiteReservations.EMPTY));
        assertNull(
            packet(scan, address, Branch.HALL_FOUR, 20, 5, 0, 1, 15, pad, 0)
                .returnTarget(plan, page, SiteReservations.EMPTY));
        CampusMePin cursor = refresh.returnTarget(plan, page, SiteReservations.EMPTY);
        assertNotNull(cursor);
        assertEquals(GT, cursor.endpoint(plan, 0));
        assertEquals(new Pos(0, GT.x, GT.y, GT.z - 5), cursor.endpoint(plan, 1));
        assertEquals(drive, cursor.endpoint(plan, 2));
        assertNull(refresh.savedMe);
        assertNull(refresh.jointReport);
        assertNull(refresh.approvedMe);
        Request alternate = packet(CampusPassageSync.SCAN_ME_B, address, Branch.HALL_FOUR, 28, 5, 0, 1, 15, pad, -1);
        CampusMePin other = alternate.returnTarget(plan, page, SiteReservations.EMPTY);
        assertNotNull(other);
        CampusJoint lower = other.address.reopen(street);
        CampusFeed lowerPower = CampusPowerStage.reopen(lower, other.address.trace);
        CampusFeed otherLine = other.reopen(lower, lowerPower);
        checkGlassCursors(lower, lowerPower, otherLine);
        assertTrue(otherLine.focusEast);
        assertTrue(otherLine.hallCable.deep);
        assertNull(otherLine.sheet());
        int action = CampusPassageSync.PIN_ME_A;
        assertNull(CampusMePin.read(plan, owner));
        for (int delta : new int[] { -1, 1 })
            assertNull(packet(action, address, Branch.HALL_FOUR, 20, 5, delta, 1, 15, pad, 49));
        assertNull(packet(action, address, Branch.HALL_FOUR, 20, 5, 0, 1, 15, pad, 81));
        assertNull(packet(action, address, Branch.HALL_FOUR, 20, 5, 0, 1, 15, 65535, 49));
        Request price = glass(CampusPassageSync.HALL_ME, address, 20);
        price.reviewPower(link, null, read);
        price.reviewMe(null, read);
        Request save = packet(action, address, Branch.HALL_FOUR, 20, 5, 0, 1, 15, pad, 49);
        assertTrue(save.matches(price));
        save.reviewPower(link, price, read);
        save.reviewMe(price, read);
        assertNotNull(save.savedMe);
        assertNull(save.approvedMe);
        assertNull(save.savedPower);
        assertSame(link.report, save.jointReport);
        assertFalse(save.savedMe.remember(plan, new NBTTagCompound()));
        assertTrue(save.savedMe.remember(plan, owner));
        CampusMePin pin = CampusMePin.read(plan, owner);
        assertNotNull(pin);
        assertEquals(49, pin.address.sector);
        org.junit.Assert.assertArrayEquals(pin.encode(), cursor.encode());
        assertNull(CampusMePin.read(START, owner));
        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
        try {
            pin.write(data);
            assertEquals(116, data.readableBytes());
            assertNotNull(CampusMePin.decode(plan, CampusJointPin.readWords(data, CampusMePin.WORDS)));
        } finally {
            data.release();
        }
        assertNull(CampusMePin.decode(plan, new int[28]));
        for (int offset = 1; offset <= 4; offset++) {
            int[] bad = pin.encode();
            bad[bad.length - offset] = -1;
            assertNull(CampusMePin.decode(plan, bad));
        }
        CampusJoint reopened = pin.address.reopen(street);
        CampusFeed power = CampusPowerStage.reopen(reopened, pin.address.trace);
        assertNull(reopened.report);
        assertTrue(power.focusEast);
        CampusFeed route = pin.reopen(reopened, power);
        assertNotNull(route);
        assertEquals(drive, street.position(route.target));
        assertEquals(5, route.room.number);
        assertFalse(route.focusEast);
        assertTrue(pin.matches(reopened, power, route, 49));
        for (boolean mv : new boolean[] { false, true }) {
            assertNull(pin.section(reopened, -1, mv));
            assertNull(pin.section(reopened, 81, mv));
            assertNull(pin.section(reopened, 0, mv));
            for (Pos p : (mv ? power : route).selected().cells) {
                int scope = plan.sector(p.x, p.z);
                CampusPowerPin part = pin.section(reopened, scope, mv);
                assertNotNull(part);
                assertEquals(scope, part.sector);
                assertTrue(part.matches(reopened, power));
                if (!mv) assertNotNull(
                    pin.at(part)
                        .reopen(reopened, power));
            }
        }
        assertEquals(49, pin.address.sector);
        assertNull(reopened.report);
        assertNull(route.sheet());
        route.focus(true, false);
        assertFalse(pin.matches(reopened, power, route, 49));
        CampusService.Machine original = street.ports.remove(0);
        try {
            assertNull(pin.reopen(reopened, power));
            assertNull(pin.section(reopened, 49, false));
            assertNull(pin.section(reopened, 49, true));
            street.ports.add(0, new CampusService.Machine(original.x, original.z, GalleryRoute.DRIVE + 1));
            assertNull(pin.reopen(reopened, power));
            assertNull(pin.section(reopened, 49, false));
            assertNull(pin.section(reopened, 49, true));
            street.ports.add(1, original);
            assertEquals(1, pin.reopen(reopened, power).port);
        } finally {
            street.ports.remove(original);
            if (!street.ports.isEmpty() && street.ports.get(0).code == GalleryRoute.DRIVE + 1) street.ports.remove(0);
            street.ports.add(0, original);
        }
        byte[] paid = price.meBills[0].pieces.clone();
        for (int i = 0; i < paid.length; i++) {
            Pos p = route.west.cells.get(i);
            if (plan.sector(p.x, p.z) == 49) paid[i] = 1;
        }
        assertNull(CampusMePin.accepted(link, power, route, false, paid, 49));
        for (int sector : new int[] { 0, 49 }) {
            Request denied = packet(action, address, Branch.HALL_FOUR, 20, 5, 0, 1, 15, pad, sector);
            denied.reviewPower(link, price, read);
            denied.reviewMe(price, p -> sector == 49 && p.equals(drive) ? Cell.UNKNOWN.ordinal() : read.applyAsInt(p));
            assertNull(denied.savedMe);
            assertNull(denied.jointReport);
        }
    }

    private static void checkPowerStops(CampusJoint link, CampusFeed run, Request price, int address,
        ToIntFunction<Pos> read) {
        CampusFeed.Branch branch = run.east;
        assertNull(price.quotes[1].obstruction(branch));
        assertNull(CampusFeed.RESCAN.obstruction(branch));
        for (boolean spare : new boolean[] { false, true }) {
            Pos stop = spare ? branch.spare.get(0) : branch.cells.get(4);
            for (Cell cell : new Cell[] { Cell.BLOCK, Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED }) {
                ToIntFunction<Pos> changed = p -> p.equals(stop) ? cell.ordinal() : read.applyAsInt(p);
                CampusFeed.Bill[] bills = CampusPowerStage.inspect(link, run, changed);
                PacketBuffer reply = new PacketBuffer(Unpooled.buffer());
                try {
                    CampusPowerStage.writeBills(reply, bills);
                    link.report.write(reply);
                    run.focus(true, false);
                    assertNotNull(CampusPowerStage.readBills(reply, link, run));
                    CampusFeed.Bill hit = run.bills[1];
                    if (cell == Cell.BLOCK) {
                        assertSame(spare ? CampusFeed.State.SPARE : CampusFeed.State.BLOCKED, hit.state);
                        assertEquals(stop, hit.obstruction(branch));
                    } else {
                        assertSame(CampusFeed.State.GAP, hit.state);
                        assertNull(hit.obstruction(branch));
                    }
                    assertNull(run.sheet());
                    assertNull(CampusWiring.snapshot(run.service.layout.plan, run));
                    Request guide = packet(CampusPassageSync.SHOW_POWER_B, address, Branch.HALL_FOUR, 0, 5, 0, 1, 15);
                    guide.reviewPower(link, price, changed);
                    assertNull(guide.approvedPower);
                    assertNull(guide.trace);
                    guide.writeGuide(reply);
                    assertEquals(cell == Cell.BLOCK ? 1 : 0, reply.readableBytes());
                    CampusProjection.Refusal expected = cell != Cell.BLOCK ? CampusProjection.Refusal.UNVERIFIED
                        : spare ? CampusProjection.Refusal.SPARE : CampusProjection.Refusal.BLOCKED;
                    assertEquals(expected, CampusProjection.Refusal.read(reply));
                    assertFalse(reply.isReadable());
                } finally {
                    reply.release();
                }
            }
        }
        run.focus(true, false);
    }

    @Test
    public void fourHallSupplyRechecksTheSelectedBranchAndTheSameWalkingBill() {
        int load = MachineFaces.encode(
            Cell.ACTIVE,
            net.minecraftforge.common.util.ForgeDirection.NORTH,
            net.minecraftforge.common.util.ForgeDirection.EAST) + MachineFaces.MV_OFFSET;
        Pos buffer = new Pos(0, GT.x, GT.y, GT.z - 5);
        Pos drive = new Pos(0, GT.x - 6, GT.y, GT.z - 1);
        ToIntFunction<Pos> ports = p -> p.equals(GT) ? load
            : p.equals(buffer) ? GalleryRoute.FEED + 2 : p.equals(drive) ? GalleryRoute.DRIVE + 3 : 0;
        Survey page = Survey
            .begin(new Pos(0, START.west + 70, 80, START.north + 79), new Pos(0, START.west + 77, 84, START.north + 88))
            .sample(ports, 400);
        CampusPlan plan = START.attach(page, "Mill", four(4).street.layout.floors);
        CampusJourney j = CampusJourney
            .select(CampusPassage.street(plan, page, SiteReservations.EMPTY, 30, 0), 1, CampusJourney.NORTH);
        int address = CampusFork.twoPairs(j);
        CampusSpan span = CampusRim.design(j, 0, Finish.COBBLE, address, Branch.HALL_FOUR, 1, 15);
        CampusJoint link = CampusJoint.link(span);
        CampusService target = CampusPassage.select(plan, page, SiteReservations.EMPTY, 30, 0, null, 0, false, null);
        CampusFeed original = new CampusFeed(target, false).link(true)
            .connect(0, true);
        CampusFeed run = CampusPowerStage.reopen(link, CampusTrace.of(original, true));
        assertNotNull(run);
        assertTrue(run.focusEast);
        assertEquals(original.east.cells, run.east.cells);
        Set<Pos> paid = new HashSet<>();
        for (int n : new int[] { 0, 4, 5, 14, 15 }) paid.add(run.east.cells.get(n));
        Map<Pos, Cell> anchors = new HashMap<>();
        for (CampusFlight.Point p : link.checks) {
            if (p.conflict == CampusDeck.Issue.SUPPORT) anchors.put(p.pos, Cell.EARTH);
            if (p.conflict == CampusDeck.Issue.ANCHOR) anchors.put(p.pos, p.target);
        }
        ToIntFunction<Pos> read = p -> paid.contains(p) ? GalleryCopper.BASE
            : anchors.containsKey(p) ? anchors.get(p)
                .ordinal() : ports.applyAsInt(p);
        span.bill = inspect(span, read, load);
        assertSame(State.CLEAR, span.bill.state);
        link.report = link.inspect(read);
        int walk = link.report.remaining();
        assertTrue(walk > 0);
        int quote = CampusPassageSync.POWER, show = CampusPassageSync.SHOW_POWER_B;
        Request price = packet(quote, address, Branch.HALL_FOUR, 0, 5, 0, 1, 15);
        assertNotNull(price);
        assertTrue(price.power.same(CampusPowerStage.of(run)));
        for (int delta : new int[] { -1, 1 }) assertNull(packet(quote, address, Branch.HALL_FOUR, 0, 5, delta, 1, 15));
        assertNull(packet(quote, address, Branch.HALL_FOUR, 0, 8, 0, 1, 15));
        assertNull(packet(quote, address, Branch.HALL_FOUR, 0, 5, 0, 1, 7));
        assertFalse(packet(show, address, Branch.HALL_FOUR, 0, 1, 0, 1, 15).matches(price));
        assertFalse(packet(CampusPassageSync.SHOW_LINK, address, Branch.HALL_FOUR, 0, 0, 0, 1, 15).matches(price));
        Set<Pos> visited = new HashSet<>();
        price.reviewPower(link, null, p -> {
            assertTrue(visited.add(p));
            return read.applyAsInt(p);
        });
        assertTrue(visited.size() <= 256);
        assertSame(CampusFeed.State.CLEAR, price.quotes[1].state);
        checkPowerStops(link, run, price, address, read);
        checkGlass(link, run, address, drive, read);
        int pin = CampusPassageSync.PIN_POWER_B;
        int pad = span.rim.start;
        while (pad < span.pads.size() && !span.includes(pad, -1)) pad++;
        assertTrue(pad < span.pads.size());
        CampusProjection.Phase supply = CampusProjection.Phase.SUPPLY;
        int phase = supply.ordinal();
        for (int delta : new int[] { -1, 1 })
            assertNull(packet(pin, address, Branch.HALL_FOUR, 49, 5, delta, 1, 15, pad, phase));
        assertNull(packet(pin, address, Branch.HALL_FOUR, 81, 5, 0, 1, 15, pad, phase));
        assertNull(packet(pin, address, Branch.HALL_FOUR, 49, 5, 0, 1, 15, 65535, phase));
        assertNull(packet(pin, address, Branch.HALL_FOUR, 49, 5, 0, 1, 15, pad, 255));
        Request save = packet(pin, address, Branch.HALL_FOUR, 49, 5, 0, 1, 15, pad, phase);
        assertNotNull(save);
        link.returnPad = save.wallPoint;
        save.reviewPower(link, price, read);
        assertNotNull(save.savedPower);
        assertNull(save.approvedPower);
        assertNull(save.trace);
        assertNotNull(save.quotes);
        NBTTagCompound owner = new NBTTagCompound();
        assertFalse(save.savedPower.remember(plan, owner));
        assertTrue(START.store(owner, plan));
        assertNull(CampusPowerPin.read(plan, owner));
        assertTrue(save.savedPower.remember(plan, owner));
        CampusPowerPin saved = CampusPowerPin.read(plan, owner);
        assertNotNull(saved);
        assertSame(supply, saved.phase);
        checkGlassPin(link, address, drive, read, owner, pad);
        assertSame(supply, CampusPowerPin.read(plan, owner).phase);
        assertEquals(49, saved.sector);
        assertNull(CampusPowerPin.read(START, owner));
        assertNull(CampusTrace.read(plan, owner));
        assertNull(CampusJointPin.readLink(plan, owner));
        CampusJoint result = saved.reopen(j.street);
        assertNotNull(result);
        assertEquals(pad, result.returnPad);
        assertEquals(run.east.cells, CampusPowerStage.reopen(result, saved.trace).east.cells);
        assertNull(result.report);
        int[] bad = saved.encode();
        bad[bad.length - 1] = -1;
        assertNull(CampusPowerPin.decode(plan, bad));
        bad = saved.encode();
        bad[bad.length - 2] = CampusPlan.COUNT;
        assertNull(CampusPowerPin.decode(plan, bad));
        Request wrong = packet(pin, address, Branch.HALL_FOUR, 0, 5, 0, 1, 15, pad, phase);
        wrong.reviewPower(link, price, read);
        assertNull(wrong.savedPower);
        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
        try {
            saved.write(data);
            assertEquals(100, data.readableBytes());
            assertNotNull(CampusPowerPin.decode(plan, CampusJointPin.readWords(data, CampusPowerPin.WORDS)));
            CampusPowerStage.writeBills(data, price.quotes);
            link.report.write(data);
            assertEquals(
                walk,
                CampusPowerStage.readBills(data, link, run)
                    .remaining());
            assertEquals(5, run.sheet().total.installed[0]);
            assertEquals(57, run.sheet().total.needed[0]);
            CampusRunSheet sheet = run.sheet();
            CampusWiring copper = CampusWiring.snapshot(plan, run);
            assertNotNull(copper);
            assertEquals(62, copper.cells.length);
            assertEquals(2, copper.installed[49]);
            assertEquals(11, copper.needed[49]);
            assertNull(saved.section(-1, supply));
            assertNull(saved.section(CampusPlan.COUNT, supply));
            assertNull(saved.section(49, null));
            for (CampusProjection.Phase p : CampusProjection.Phase.values()) {
                int cursor = -1;
                Set<Integer> unique = new HashSet<>();
                for (int n = 0; n < sheet.total.needed[p.ordinal()]; n++) {
                    cursor = copper.nextGap(-1, p, cursor);
                    assertTrue(cursor >= 0 && copper.missing(cursor) && unique.add(cursor));
                    if (p != CampusProjection.Phase.ALL) assertSame(p, copper.phase(cursor));
                }
                assertEquals(sheet.first(-1, p), copper.nextGap(-1, p, cursor));
                for (int i : sheet.order) {
                    int first = sheet.first(i, p);
                    assertEquals(first, copper.nextGap(i, p, -1));
                    int start = copper.start(i, p);
                    if (first >= 0) assertEquals(first, start);
                    if (start < 0) continue;
                    assertEquals(i, copper.sector(start));
                    CampusPowerPin sectionPin = saved.section(i, p);
                    assertSame(saved.trace, sectionPin.trace);
                    assertSame(saved.wall, sectionPin.wall);
                    assertEquals(i, sectionPin.sector);
                    assertSame(p, sectionPin.phase);
                }
            }
            assertEquals(-1, copper.start(0, supply));
            assertEquals(-1, copper.start(49, CampusProjection.Phase.RISER));
            org.junit.Assert.assertArrayEquals(
                saved.encode(),
                CampusPowerPin.read(plan, owner)
                    .encode());
            assertEquals(3, sheet.sectors[49].needed[phase]);
            assertEquals(19, sheet.sectors[50].needed[phase]);
            assertEquals(sheet.first(49, supply), sheet.next(-1, supply));
            assertEquals(sheet.first(50, supply), sheet.next(49, supply));
            assertEquals(sheet.first(49, supply), sheet.next(50, supply));
            assertTrue(run.focusGap(49, supply));
            assertFalse(run.focusGap(49, CampusProjection.Phase.RISER));
            assertEquals(sheet.first(49, supply), run.step());
            Request guide = packet(show, address, Branch.HALL_FOUR, 0, 5, 0, 1, 15);
            guide.reviewPower(link, price, read);
            assertNotNull(guide.trace);
            data.clear();
            guide.writeGuide(data);
            CampusProjection view = CampusProjection.read(run, true, data, run.sector());
            assertNotNull(view);
            assertEquals(run.sectorNeed(), view.missing(CampusProjection.Phase.ALL));
            int seam = view.nextSeam(-1, supply);
            assertTrue(seam > 0);
            assertEquals(seam, copper.nextSeam(-1));
            assertEquals(49, copper.from(seam));
            assertEquals(50, copper.sector(seam));
            int current = -1;
            for (int i = 1; i < copper.cells.length; i++) {
                if (copper.sector(i - 1) == copper.sector(i)) {
                    assertEquals(-1, copper.from(i));
                    continue;
                }
                assertEquals(i, copper.nextSeam(current));
                current = i;
                assertEquals(copper.sector(i - 1), copper.from(i));
            }
            assertEquals(seam, copper.nextSeam(current));
            assertEquals("E6", view.sectorName(seam - 1));
            assertEquals("F6", view.sectorName(seam));
            assertEquals(-1, view.nextSeam(seam, supply));
            assertEquals(-1, view.nextSeam(-1, CampusProjection.Phase.RISER));
            assertTrue(view.nextSeam(seam, CampusProjection.Phase.ALL) > seam);
            assertFalse(view.gap(seam, supply));
            assertEquals(3, view.missing(supply));
            data.clear();
            CampusPowerStage.writeBills(data, price.quotes);
            link.report.write(data);
            data.setByte(0, 73);
            assertNull(CampusPowerStage.readBills(data, link, run));
            assertNull(run.sheet());
        } finally {
            data.release();
        }
        for (int changed : new int[] { 0, GalleryCopper.BASE + 1, Cell.PRIVATE.ordinal(), Cell.UNKNOWN.ordinal() }) {
            Request stale = packet(show, address, Branch.HALL_FOUR, 0, 5, 0, 1, 15);
            stale.reviewPower(link, price, p -> p.equals(run.east.cells.get(4)) ? changed : read.applyAsInt(p));
            assertNull(stale.approvedPower);
            assertNull(stale.trace);
            Request staleSave = packet(pin, address, Branch.HALL_FOUR, 49, 5, 0, 1, 15, pad, phase);
            staleSave.reviewPower(link, price, p -> p.equals(run.east.cells.get(4)) ? changed : read.applyAsInt(p));
            assertNull(staleSave.savedPower);
            assertNull(staleSave.quotes);
        }
        CampusSpan.Pad wall = span.pads.get(span.rim.start);
        span.bill = inspect(span, p -> p.equals(wall.pos) ? wall.target.ordinal() : read.applyAsInt(p), load);
        link.report = link.inspect(read);
        assertEquals(walk - 1, link.report.remaining());
        Request stale = packet(show, address, Branch.HALL_FOUR, 0, 5, 0, 1, 15);
        stale.reviewPower(link, price, read);
        assertNull(stale.approvedPower);
        PacketBuffer hidden = new PacketBuffer(Unpooled.buffer());
        try {
            stale.writeGuide(hidden);
            assertFalse(hidden.isReadable());
            assertNull(stale.trace);
        } finally {
            hidden.release();
        }
        Request changedWall = packet(pin, address, Branch.HALL_FOUR, 49, 5, 0, 1, 15, pad, phase);
        changedWall.reviewPower(link, price, read);
        assertNull(changedWall.savedPower);
    }

    private static CampusJourney four(int height) {
        CampusLayout layout = first(true, height).street.layout;
        CampusRooms.Bay west = layout.floors.rooms.find(30);
        CampusFloors floors = layout.floors.patch(30, west.edit(0, CampusRooms.Action.PIN).bay);
        CampusAvenue road = new CampusAvenue(new CampusLayout(START, floors, layout.page, SiteReservations.EMPTY));
        assertTrue(road.canDivide());
        floors = floors.patch(30, road.divide().bay);
        CampusPlan plan = START.attach(layout.page, "Mill", floors);
        return CampusJourney
            .select(CampusPassage.street(plan, layout.page, SiteReservations.EMPTY, 30, 0), 1, CampusJourney.NORTH);
    }

    @Test
    public void twoPairsKeepEveryDoorInOneByteAndBindTheProjectionToThePairing() {
        for (int a = 0; a < 8; a++) {
            Set<Integer> seen = new HashSet<>();
            for (int b = 0; b < 8; b++) for (int c = 0; c < 8; c++) for (int d = 0; d < 8; d++) {
                int address = CampusFork.four(a, b, c, d);
                if (a / 4 == b / 4 || b / 4 != c / 4 || d / 4 != a / 4 || a == d || b == c) {
                    assertEquals(-1, address);
                    continue;
                }
                assertTrue(seen.add(address) && CampusFork.valid(a, address) && CampusFork.connected(address));
                assertEquals(4, CampusFork.count(address));
                assertEquals(b, CampusFork.doorKey(a, address, 1));
                assertEquals(c, CampusFork.doorKey(a, address, 2));
                assertEquals(d, CampusFork.doorKey(a, address, 3));
            }
            assertEquals(36, seen.size());
        }
        CampusJourney j = four(4);
        int normal = CampusFork.twoPairs(j), alternate = CampusFork.four(0, 5, 4, 1);
        assertEquals(CampusFork.four(0, 4, 5, 1), normal);
        assertEquals(-1, CampusFork.twoPairs(first(true)));
        assertNull(CampusFork.design(first(true), 0, Finish.BRICK, normal));
        Request prior = packet(CampusPassageSync.LINK, normal, Branch.HALL_FOUR, 0, 0, 0, 1, 15);
        assertNotNull(prior);
        assertTrue(packet(CampusPassageSync.SHOW_LINK, normal, Branch.HALL_FOUR, 0, 0, 0, 1, 15).matches(prior));
        assertFalse(packet(CampusPassageSync.SHOW_LINK, alternate, Branch.HALL_FOUR, 0, 0, 0, 1, 15).matches(prior));
        for (int mask : new int[] { 0, 7, 8, 31, 255 })
            assertNull(packet(CampusPassageSync.LINK, normal, Branch.HALL_FOUR, 0, 0, 0, 1, mask));
        assertNull(packet(CampusPassageSync.LINK, ADDRESS, Branch.HALL_FOUR, 0, 0, 0, 1, 15));
    }

    @Test
    public void fourthHallObstructionGivesALocationOnlyForAnAccessibleBlock() {
        CampusJourney route = four(4);
        CampusSpan span = CampusRim
            .design(route, 0, Finish.COBBLE, CampusFork.twoPairs(route), Branch.HALL_FOUR, 1, 15);
        CampusJoint joint = CampusJoint.link(span);
        Pad wall = span.pads.get(span.rim.start);
        Bill original = inspect(span, p -> 0);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (Cell cell : new Cell[] { Cell.BLOCK, Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE }) {
                span.bill = inspect(span, p -> p.equals(wall.pos) ? cell.ordinal() : 0);
                assertFalse(span.approved(original, wall.sector));
                assertSame(cell == Cell.BLOCK ? State.BLOCKED : State.GAP, span.bill.state);
                packet.clear();
                span.bill.write(packet);
                joint.readLowerStop(packet);
                assertNull(joint.report);
                if (cell == Cell.BLOCK) {
                    assertEquals(span.rim.start, joint.lowerStop.stop);
                    assertEquals(6, span.rim.group.owner(joint.lowerStop.stop).room.number);
                } else assertNull(joint.lowerStop);
            }
        } finally {
            packet.release();
        }
    }

    @Test
    public void tallestTwoPairsCreditTheSharedThresholdAndCanStartOnEitherBank() {
        CampusJourney j = four(16);
        CampusLayout layout = j.street.layout;
        for (int bank = 30; bank <= 31; bank++) {
            CampusJourney route = CampusJourney.select(
                CampusPassage.street(layout.plan, layout.page, SiteReservations.EMPTY, bank, 0),
                1,
                CampusJourney.NORTH);
            CampusSpan span = CampusRim
                .design(route, 1, Finish.BRICK, CampusFork.twoPairs(route), Branch.HALL_FOUR, 1, 15);
            assertNotNull(span);
            assertEquals("5+7/6+8", span.pair.numbers(span));
            Pad sill = span.pads.get(
                java.util.stream.IntStream.range(0, span.paving.walk)
                    .filter(i -> span.paving.includes(i, Branch.SILLS))
                    .findFirst()
                    .getAsInt());
            span.bill = inspect(span, p -> p.equals(sill.pos) ? sill.target.ordinal() : 0);
            assertSame(State.CLEAR, span.bill.state);
            CampusRim.Totals totals = new CampusRim.Totals(span, -1);
            assertEquals(span.pads.size() - 1, totals.missing);
            assertTrue(totals.owed(3) > 0 && totals.first(3) >= span.rim.start);
            PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            try {
                span.bill.write(buf);
                assertTrue(buf.readableBytes() < 2552);
                assertTrue(span.bill.same(span.read(buf)));
                int at = span.next(-1, -1);
                CampusJointPin pin = CampusJointPin.floor(span, at);
                buf.clear();
                pin.write(buf);
                assertEquals(
                    "5+7/6+8",
                    CampusJointPin.decode(layout.plan, CampusJointPin.readWords(buf))
                        .halls());
            } finally {
                buf.release();
            }
        }
    }

    @Test
    public void stageKeepsBothAddressesAndChoosesOnlyRemainingWorkInThatPhase() {
        for (int side = 0; side < 2; side++) {
            verifyReturn(CampusRim.design(first(true), side, Finish.BRICK, ADDRESS, Branch.HALL_THREE, 2, 5), "5+7");
            verifyReturn(
                CampusRim.design(four(4), side, Finish.BRICK, CampusFork.four(0, 5, 4, 1), Branch.HALL_FOUR, 2, 15),
                "5+8/6+7");
        }
    }

    private static void verifyReturn(CampusSpan span, String halls) {
        CampusPlan plan = span.journey.street.layout.plan;
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(START.store(owner, plan));
        CampusJoint joint = CampusJoint.link(span);
        Map<Pos, Cell> world = new HashMap<>();
        for (CampusFlight.Point p : joint.checks) {
            if (p.conflict == CampusDeck.Issue.SUPPORT) world.put(p.pos, Cell.EARTH);
            if (p.conflict == CampusDeck.Issue.ANCHOR) world.put(p.pos, p.target);
        }
        ToIntFunction<Pos> read = p -> p.equals(GT) ? FACE
            : world.getOrDefault(p, Cell.AIR)
                .ordinal();
        span.bill = inspect(span, read);
        joint.report = joint.inspect(read);
        int wall = span.next(-1, -1), start = joint.report.first(2);
        assertTrue(start >= 0 && wall >= 0);
        assertTrue(
            CampusJointPin.floor(span, wall)
                .remember(plan, owner));
        assertNull(CampusJointPin.readLink(plan, owner));
        assertNull(CampusJointPin.of(joint, start));
        joint.returnPad = span.next(-1, wall);
        assertTrue(
            CampusJointPin.of(joint, start)
                .remember(plan, owner));
        CampusJointPin saved = CampusJointPin.readLink(plan, owner);
        assertEquals(
            wall,
            CampusJointPin.read(plan, owner)
                .pavingIndex(span));
        assertEquals(joint.returnPad, saved.wall.pavingIndex(span));
        assertEquals(halls, saved.wall.halls());
        assertEquals(2, saved.phase);
        assertEquals(start, saved.next(joint));
        PacketBuffer stop = new PacketBuffer(Unpooled.buffer());
        try {
            new Bill(State.BLOCKED, wall, 0, null).write(stop);
            joint.readLowerStop(stop);
            assertEquals(wall, joint.lowerStop.stop);
            stop.clear();
            new Bill(State.GAP, wall, 0, null).write(stop);
            joint.readLowerStop(stop);
            assertNull(joint.lowerStop);
            stop.clear();
            new Bill(State.BLOCKED, wall, 1, null).write(stop);
            joint.readLowerStop(stop);
            assertNull(joint.lowerStop);
            stop.clear();
            new Bill(State.BLOCKED, wall, 0, null).write(stop);
            stop.writeByte(0);
            joint.readLowerStop(stop);
            assertNull(joint.lowerStop);
        } finally {
            stop.release();
        }
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            saved.write(buf);
            assertEquals(60, buf.readableBytes());
            int[] words = CampusJointPin.readWords(buf, CampusJointPin.LINK_WORDS);
            assertEquals(
                start,
                CampusJointPin.decodeLink(plan, words)
                    .index(joint));
            assertNull(CampusJointPin.decode(plan, words));
            assertNull(CampusJointPin.decodeLink(plan, java.util.Arrays.copyOf(words, 14)));
            words[11] = 1;
            assertEquals(
                -1,
                CampusJointPin.decodeLink(plan, words)
                    .index(joint));
            words[11] = 3;
            assertNull(CampusJointPin.decodeLink(plan, words));
            words[11] = 2;
            words[0]++;
            assertNull(CampusJointPin.decodeLink(plan, words));
        } finally {
            buf.release();
        }
        JointBatch upper = JointBatch.select(joint, start, JointBatch.Axis.PHASE, null);
        int step = joint.report.first(1);
        CampusFlight.Point at = joint.checks.get(start);
        world.put(at.pos, at.target);
        joint.report = joint.inspect(read);
        assertEquals(upper.gaps.nextSetBit(start + 1), saved.next(joint));
        Pos obstacle = joint.checks.get(step).pos;
        world.put(obstacle, Cell.BLOCK);
        joint.report = joint.inspect(read);
        assertEquals(step, saved.next(joint));
        world.remove(obstacle);
        for (int i = upper.gaps.nextSetBit(0); i >= 0; i = upper.gaps.nextSetBit(i + 1)) {
            CampusFlight.Point p = joint.checks.get(i);
            world.put(p.pos, p.target);
        }
        joint.report = joint.inspect(read);
        assertTrue(joint.report.count(1) > 0);
        assertEquals(-1, saved.next(joint));
        span.rim.layer++;
        assertEquals(-1, saved.index(joint));
    }

    @Test
    public void stairOwnsTwentyTilesAndEveryCompanionRemainsBinding() {
        assertNull(CampusJoint.link(shell(Branch.HALL_ONE, 0)));
        for (int side = 0; side <= 1; side++) {
            CampusSpan span = CampusRim
                .design(first(true), side, Finish.BRICK, ADDRESS, Branch.HALL_THREE, 1, side == 0 ? 5 : 6);
            verifyJoint(span);
            CampusJourney j = four(4);
            int address = CampusFork.twoPairs(j);
            for (String names : new String[] { "5+7/6+8", "5+8/6+7" }) {
                CampusSpan group = CampusRim.design(j, side, Finish.BRICK, address, Branch.HALL_FOUR, 1, 15);
                assertNotNull(group);
                assertEquals(
                    names,
                    CampusCrossing.street(group)
                        .numbers());
                assertEquals(6, group.rim.room.number);
                assertEquals(address, group.pair.address());
                CampusSpan fromStorey = CampusCrossing.street(group)
                    .toGallery(j.street, side);
                assertEquals(side, fromStorey.side);
                assertEquals(15, fromStorey.rim.group.mask);
                assertEquals(address, fromStorey.pair.address());
                assertNull(fromStorey.bill);
                verifyJoint(group);
                address = group.pair.swapped();
            }
        }
    }

    private static void verifyJoint(CampusSpan span) {
        CampusJoint joint = CampusJoint.link(span);
        assertNotNull(joint);
        assertTrue(joint.whole && joint.separateStreet && joint.linked());
        assertEquals(24, joint.seam);
        Map<Pos, Cell> world = new HashMap<>();
        Set<Pos> priced = new HashSet<>();
        Pad landing = null;
        for (Pad p : span.pads) {
            if (p.shared) landing = p;
            assertTrue(priced.add(p.pos));
        }
        for (CampusFlight.Point p : joint.checks) {
            if (p.conflict == CampusDeck.Issue.SUPPORT) world.put(p.pos, Cell.EARTH);
            if (p.conflict == CampusDeck.Issue.ANCHOR) world.put(p.pos, p.target);
            if (joint.priced(p)) priced.add(p.pos);
        }
        ToIntFunction<Pos> sample = p -> p.equals(GT) ? FACE
            : world.getOrDefault(p, Cell.AIR)
                .ordinal();
        span.bill = inspect(span, sample);
        Set<Pos> visited = new HashSet<>();
        CampusJoint.Report r = joint.inspect(p -> {
            assertTrue(visited.add(p));
            return sample.applyAsInt(p);
        });
        assertTrue(visited.contains(GT) && visited.size() <= CampusJourney.LIMIT);
        assertNotNull(r);
        assertTrue(r.faults.isEmpty());
        assertEquals(span.pads.size() - 20, r.before.total);
        assertEquals(priced.size(), r.before.total + r.installed + r.gaps.cardinality());
        int material = 0;
        for (Cell c : Cell.values()) material += r.combined(c);
        assertEquals(r.remaining(), material);
        joint.report = r;
        java.util.BitSet union = new java.util.BitSet();
        for (int phase = 0; phase < 3; phase++) {
            if (r.count(phase) == 0) {
                assertEquals(-1, r.first(phase));
                continue;
            }
            JointBatch selected = JointBatch.select(joint, r.first(phase), JointBatch.Axis.PHASE, null);
            assertEquals(phase, selected.key);
            assertEquals(r.count(phase), selected.gaps.cardinality());
            assertFalse(union.intersects(selected.gaps));
            union.or(selected.gaps);
        }
        assertEquals(r.gaps, union);
        assertEquals(
            priced.stream()
                .filter(p -> !world.containsKey(p))
                .count(),
            material);

        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            r.write(buf);
            assertTrue(buf.readableBytes() < 3600);
            assertTrue(r.same(joint.read(buf)));
            buf.readerIndex(0);
            buf.writeByte(0);
            assertNull(joint.read(buf));
            buf.readerIndex(0);
            buf.writerIndex(buf.writerIndex() - 2);
            assertNull(joint.read(buf));
        } finally {
            buf.release();
        }
        span.bill = r.before.bill;
        world.put(landing.pos, Cell.QUARTZ);
        assertNull(joint.inspect(sample));
        world.remove(landing.pos);
        world.put(landing.at(1), Cell.BLOCK);
        assertNull(joint.inspect(sample));
        world.remove(landing.at(1));
        CampusFlight.Point step = joint.checks.stream()
            .filter(CampusFlight.Point::stair)
            .findFirst()
            .get();
        world.put(step.pos, Cell.UNKNOWN);
        assertNull(joint.inspect(sample));
        world.put(step.pos, Cell.BLOCK);
        CampusJoint.Report blocked = joint.inspect(sample);
        assertEquals(-1, blocked.remaining());
        assertEquals(-1, blocked.combined(Cell.GLASS));
        assertFalse(r.same(blocked));
        world.remove(step.pos);
        joint.report = r;
        CampusJoint.Guide guide = new CampusJoint.Guide(joint);
        world.put(step.pos, step.target);
        for (int page = 0; page < guide.pages(); page++) {
            Set<Pos> tick = new HashSet<>();
            assertTrue(guide.refreshPage(p -> {
                assertTrue(tick.add(p));
                return world.getOrDefault(p, Cell.AIR);
            }, page));
            assertTrue(tick.size() <= CampusJourney.LIMIT);
        }
        assertEquals(r.gaps.cardinality() - 1, guide.remaining.cardinality());
        world.remove(step.pos);
        assertFalse(guide.refreshPage(p -> world.getOrDefault(p, Cell.AIR), 0));
        Pad other = span.pads.get(span.pair.fourth == null ? span.rim.group.start : span.rim.start);
        world.put(other.pos, other.target);
        span.bill = inspect(span, sample);
        assertFalse(r.same(joint.inspect(sample)));
        // Joint, street and floors precede the first shell page.
        assertTrue(guide.refreshPage(p -> world.getOrDefault(p, Cell.AIR), 2));
        assertFalse(
            guide.refreshPage(
                p -> world.getOrDefault(p, Cell.AIR),
                3 + (span.pair.fourth == null ? 0 : span.rim.group.pages() - span.rim.pages)));
    }

    @Test
    public void groupedShellsHaveOneStableUnionAndAnIndependentFirstGapForEveryHall() {
        for (int side = 0; side < 2; side++) for (int mask : new int[] { 3, 5, 6, 7 }) {
            Map<Pos, Cell> expected = new HashMap<>();
            CampusSpan floor = CampusPaving.design(first(true), side, Finish.BRICK, ADDRESS);
            for (Pad p : floor.pads) assertNull(expected.put(p.pos, p.target));
            for (Branch b : CampusPaving.HALLS) if ((mask & CampusRim.bit(b)) != 0) {
                CampusSpan solo = shell(b, side);
                for (int i = solo.rim.start; i < solo.pads.size(); i++) {
                    Pad p = solo.pads.get(i);
                    assertNull(expected.put(p.pos, p.target));
                }
            }
            CampusSpan previous = null;
            for (Branch b : CampusPaving.HALLS) {
                CampusSpan span = CampusRim.design(first(true), side, Finish.BRICK, ADDRESS, b, 1, mask);
                if ((mask & CampusRim.bit(b)) == 0) {
                    assertNull(span);
                    continue;
                }
                assertEquals(expected.size(), span.pads.size());
                Set<Pos> positions = new HashSet<>();
                for (int i = 0; i < span.pads.size(); i++) {
                    Pad p = span.pads.get(i);
                    assertTrue(positions.add(p.pos));
                    assertSame(expected.get(p.pos), p.target);
                    if (previous != null) assertEquals(previous.pads.get(i).pos, p.pos);
                }
                previous = span;
                Pad corner = span.pads.get(span.rim.start);
                span.bill = inspect(span, p -> p.equals(corner.pos) ? corner.target.ordinal() : 0);
                assertSame(State.CLEAR, span.bill.state);
                CampusRim.Totals totals = new CampusRim.Totals(span, -1);
                assertEquals(expected.size() - 1, totals.missing);
                assertEquals(floor.pads.size(), totals.walk + totals.floor);
                assertEquals(totals.missing, totals.walk + totals.floor + totals.wall + totals.roof);
                assertEquals(totals.wall + totals.roof, totals.owed(0) + totals.owed(1) + totals.owed(2));
                CampusRim.Totals walls = new CampusRim.Totals(span, -1, CampusRim.Phase.WALL);
                CampusRim.Totals roof = new CampusRim.Totals(span, -1, CampusRim.Phase.ROOF);
                assertEquals(totals.wall, walls.missing);
                assertEquals(totals.roof, roof.missing);
                assertEquals(walls.missing + 1, walls.total);
                assertEquals(roof.missing, roof.total);
                assertEquals(totals.total, floor.pads.size() + walls.total + roof.total);
                for (int n = 0; n < 3; n++) {
                    assertEquals(totals.owed(n), walls.owed(n) + roof.owed(n));
                    if (roof.first(n) >= 0) {
                        CampusRim member = span.rim.group.member(CampusPaving.HALLS[n]);
                        assertEquals(member.room.height, member.courseAt(roof.first(n)));
                        assertFalse(member.infill(roof.first(n) - 1));
                        assertEquals(span.pads.get(roof.first(n)).pos.y, span.pads.get(roof.first(n) - 1).pos.y);
                    }
                }
                int sectionTotal = 0;
                for (int sector : span.sectors) sectionTotal += new CampusRim.Totals(span, sector).missing;
                assertEquals(totals.missing, sectionTotal);
                for (int n = 0; n < 3; n++) {
                    CampusRim r = span.rim.group.member(CampusPaving.HALLS[n]);
                    if (r == null) {
                        assertEquals(-1, totals.first(n));
                        assertEquals(0, totals.owed(n));
                    } else {
                        assertEquals(r.start + (r == span.rim ? 1 : 0), totals.first(n));
                        assertEquals(1, r.courseAt(totals.first(n)));
                        assertEquals(r.layers, r.courseAt(r.start + totals.owed(n) - (r == span.rim ? 0 : 1)));
                    }
                }
            }
        }
    }

    @Test
    public void installedCoursesLeadToRoofAndUnrelatedChangesStopTheSectorGuide() {
        CampusSpan span = CampusRim.design(first(true, 16), 0, Finish.BRICK, ADDRESS, Branch.HALL_THREE, 1, 7);
        CampusRim first = span.rim.group.member(Branch.HALL_ONE);
        Map<Pos, Cell> world = new HashMap<>();
        for (int i = first.start; first.contains(i) && !first.infill(i); i++) {
            Pad p = span.pads.get(i);
            world.put(p.pos, p.target);
        }
        span.bill = inspect(
            span,
            p -> world.getOrDefault(p, Cell.AIR)
                .ordinal());
        assertSame(State.CLEAR, span.bill.state);
        CampusRim.Totals totals = new CampusRim.Totals(span, -1);
        assertEquals(first.room.height, first.courseAt(totals.first(0)));
        int cursor = span.next(-1, -1), sector = span.pads.get(cursor).sector;
        CampusSpan.Guide guide = new CampusSpan.Guide(span, sector, cursor);
        assertEquals(2 + span.rim.group.pages(), guide.pages());
        for (int page = 0; page < guide.pages(); page++) {
            Set<Pos> tick = new HashSet<>();
            assertTrue(guide.refreshPage(p -> {
                assertTrue(tick.add(p));
                return world.getOrDefault(p, Cell.AIR);
            }, page));
            assertTrue(tick.size() <= CampusJourney.LIMIT);
        }
        Pad roof = span.pads.get(totals.first(0));
        assertFalse(guide.gaps.get(totals.first(0)));
        world.put(roof.pos, roof.target);
        boolean running = true;
        for (int page = 0; page < guide.pages(); page++)
            running &= guide.refreshPage(p -> world.getOrDefault(p, Cell.AIR), page);
        assertFalse(running);
        Bill old = span.bill;
        span.bill = inspect(
            span,
            p -> world.getOrDefault(p, Cell.AIR)
                .ordinal());
        assertFalse(span.approved(old, sector));
        assertSame(State.GAP, inspect(span, p -> p.equals(roof.pos) ? Cell.UNKNOWN.ordinal() : 0).state);
    }

    @Test
    public void pinRestoresTheSetAndRejectsAmbiguousMasksAndEarthOnEarlierWalls() {
        CampusSpan span = CampusRim.design(first(true), 0, Finish.BRICK, ADDRESS, Branch.HALL_THREE, 2, 5);
        CampusPlan plan = span.journey.street.layout.plan;
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(START.store(owner, plan));
        span.bill = inspect(span, p -> 0);
        int i = span.next(-1, -1);
        CampusJointPin pin = CampusJointPin.floor(span, i);
        assertTrue(pin.remember(plan, owner));
        pin = CampusJointPin.read(plan, owner);
        assertEquals(5, pin.mask);
        assertEquals("5+7", pin.halls());
        assertEquals(
            i,
            pin.pavingIndex(
                CampusRim.design(first(true), 0, pin.finish, pin.partner, pin.paving, pin.layer, pin.mask)));
        assertEquals(
            -1,
            pin.pavingIndex(CampusRim.design(first(true), 0, pin.finish, pin.partner, pin.paving, pin.layer, 7)));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            pin.write(buf);
            assertEquals(44, buf.readableBytes());
            int[] words = CampusJointPin.readWords(buf);
            for (int bad : new int[] { 1, 3, 4, 13, 127, 255 }) {
                words[7] = (words[7] & 0xffffff) | (bad << 24);
                assertNull(CampusJointPin.decode(plan, words));
            }
            words[7] &= 0xffffff;
            assertEquals(4, CampusJointPin.decode(plan, words).mask);
            buf.clear();
            span.bill.write(buf);
            assertTrue(buf.readableBytes() <= 2552);
            assertTrue(span.bill.same(span.read(buf)));
            int off = span.rim.group.start - span.paving.walk;
            buf.readerIndex(0);
            buf.setByte(1 + span.paving.walk + off / 4, 2 << (2 * (off % 4)));
            assertSame(CampusSpan.RESCAN, span.read(buf));
        } finally {
            buf.release();
        }
    }

    @Test
    public void rowSwitchesReuseOnlyTheSelectedWorkshopQuote() {
        int quote = CampusPassageSync.RIM, show = CampusPassageSync.SHOW_RIM, pin = CampusPassageSync.PIN_RIM;
        Branch hall = Branch.HALL_THREE;
        Request prior = packet(quote, ADDRESS, hall, 0, 0, 0, 1);
        for (int action : new int[] { quote, show, pin }) {
            for (int delta : new int[] { -1, 1 }) assertNull(packet(action, ADDRESS, hall, 67, 400, delta, 1));
            for (int layer : new int[] { 0, 33, 255 }) assertNull(packet(action, ADDRESS, hall, 67, 400, 0, layer));
            assertNull(packet(action, ADDRESS, Branch.ROOMS, 67, 400, 0, 1));
            if (action == quote) continue;
            Request req = packet(action, ADDRESS, hall, 76, 408, 0, 2);
            assertEquals(2, req.layer);
            assertTrue(req.matches(prior));
            assertFalse(req.matches(packet(quote, ADDRESS, Branch.HALL_TWO, 0, 0, 0, 1)));
            assertFalse(req.matches(packet(CampusPassageSync.PAVING, ADDRESS, Branch.ALL, 0, 0, 0)));
            assertNull(packet(action, ADDRESS, hall, -1, 400, 0, 1));
        }
        assertNull(packet(pin, ADDRESS, hall, 67, 65535, 0, 1));
    }

    @Test
    public void eyeLevelShowsTheChosenCornerPaneAndRoofTile() {
        CampusSpan span = shell(Branch.HALL_ONE, 0);
        span.bill = inspect(span, p -> 0);
        ServiceScene scene = new ServiceScene(span.journey.street);
        int[] pixels = new int[GalleryRenderer.W * GalleryRenderer.H];
        for (int row = 1; row <= span.rim.layers; row++) {
            span.rim.layer = row;
            int at = span.next(-1, -1);
            scene.crossing(span, at);
            GalleryRenderer renderer = new GalleryRenderer(scene);
            for (int n = 0; n < 8; n++) {
                scene.crossing(span, at);
                renderer.paint(pixels, scene.x, scene.z, scene.heading);
                boolean visible = false;
                for (int y = 48; y < 210; y++) for (int x = 0; x < GalleryRenderer.W; x++)
                    if ((pixels[y * GalleryRenderer.W + x] & 0xffffff) == JointScene.PLACEMENT) visible = true;
                assertTrue("row " + row + " at " + at, visible);
                at = span.next(-1, at + 6);
            }
        }
    }

    @Test
    public void shortDoorStaysOpenAndUpperBandsRecheckTheirLastSupport() {
        for (int height : new int[] { 4, 9, 10, 11, 16 }) {
            CampusJourney j = first(true, height);
            CampusSpan span = CampusRim.design(j, 0, Finish.COBBLE, ADDRESS, Branch.HALL_THREE, 1);
            assertNotNull("height " + height, span);
            CampusRim rim = span.rim;
            assertEquals(height == 4 ? 2 : height - 1, rim.layers);
            assertNull(CampusRim.design(j, 0, Finish.COBBLE, ADDRESS, Branch.HALL_THREE, rim.layers + 1));
            span.bill = inspect(span, p -> 0);
            assertSame(State.CLEAR, span.bill.state);
            assertEquals(height > 4, rim.infill(span.pads.size() - 1));
            if (height <= 10) continue;
            assertEquals(2, rim.pages);
            CampusPaving.Scan scan = new CampusPaving.Scan(span);
            assertNull(scan.advance(p -> p.equals(GT) ? FACE : 0));
            assertNull(scan.advance(p -> p.equals(GT) ? FACE : 0));
            Pad support = span.pads.get(rim.seams[1].nextSetBit(0));
            assertSame(
                CampusSpan.RESCAN,
                scan.advance(p -> p.equals(GT) ? FACE : p.equals(support.pos) ? support.target.ordinal() : 0));
        }
    }
}
