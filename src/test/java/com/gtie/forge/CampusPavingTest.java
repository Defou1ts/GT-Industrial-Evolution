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
        int pages = span.rim == null ? 2 : span.rim.pages + 2;
        for (int i = 0; i < 2 * pages; i++) {
            Set<Pos> tick = new HashSet<>();
            Bill b = scan.advance(p -> {
                assertTrue(tick.add(p));
                return p.equals(GT) ? FACE : read.applyAsInt(p);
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
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        boolean show = action != CampusPassageSync.PAVING && action != CampusPassageSync.RIM;
        boolean rim = action >= CampusPassageSync.RIM;
        try {
            buf.writeByte(partner);
            if (show || rim) buf.writeByte(branch.ordinal());
            if (rim) buf.writeByte(layer);
            if (show) {
                if (action == CampusPassageSync.PIN_PAVING || action == CampusPassageSync.PIN_RIM)
                    buf.writeShort(point);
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

    private static CampusSpan shell(Branch hall, int side) {
        CampusSpan span = CampusRim.design(first(true), side, Finish.BRICK, ADDRESS, hall, 1);
        assertNotNull("hall " + hall + " side " + side, span);
        return span;
    }

    @Test
    public void everyCourseOwnsEachBlockOnceAndKeepsTheDoorAndHatchesOpen() {
        for (Branch hall : CampusPaving.HALLS) for (int side = 0; side <= 1; side++) {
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
