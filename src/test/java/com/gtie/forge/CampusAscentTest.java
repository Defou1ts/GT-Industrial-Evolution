package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.Result;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusService.Route;
import com.gtie.forge.CampusStair.Step;
import com.gtie.forge.CampusWalk.Entry;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusAscentTest {

    private static final CampusPlan ORIGIN = CampusPlan.start(new Pos(0, -1, 80, -17));
    private static final Survey DOOR = Survey.capture(pos(49, 80, 123), pos(68, 83, 142), p -> Cell.AIR);

    private static Pos pos(int x, int y, int z) {
        return new Pos(0, ORIGIN.west + x, y, ORIGIN.north + z);
    }

    private static CampusPlan plan(int rise) {
        CampusFloors levels = CampusFloors.EMPTY.edit(0, "Shop", 80, rise)
            .edit(1, "Roof", 110, 4)
            .edit(2, "Gallery", 80 + rise, 4);
        CampusRooms.Bay bay = CampusRooms.layout(levels, 30)
            .window(0, 1).bay.edit(0, Action.PIN).bay;
        if (!bay.room(0)
            .alongX()) bay = bay.edit(0, Action.REROUTE).bay;
        return ORIGIN.attach(DOOR, "Mill", levels.patch(30, bay));
    }

    private static CampusService select(int rise, Entry side, Survey page) {
        return CampusAscent.select(plan(rise), page, SiteReservations.EMPTY, 30, 0, 2, side);
    }

    @Test
    public void bothCoresJoinTheNamedGalleryWithoutWalkingOverTheShaft() {
        for (int rise = 3; rise <= 16; rise++) for (Entry side : new Entry[] { Entry.D6, Entry.F6 }) {
            CampusService service = select(rise, side, DOOR);
            Route r = service.route;
            assertTrue(r.issue, r.arrived());
            assertEquals("Gallery", service.layout.floors.get(service.level).name);
            assertSame(r.current(), r.path.get(0).part);
            assertTrue(r.path.size() <= CampusService.MAX_STEPS);
            Set<Pos> headroom = new HashSet<>();
            Part last = null;
            int treads = 0;
            for (Step step : r.path) {
                Part p = step.part;
                assertFalse(p.meets(r.hatch.x, r.hatch.z, 2, 2));
                if (last != null) {
                    int dx = Math.min(last.x + last.width, p.x + p.width) - Math.max(last.x, p.x);
                    int dz = Math.min(last.z + last.depth, p.z + p.depth) - Math.max(last.z, p.z);
                    assertTrue(dx >= 0 && dz >= 0 && (dx == 2 || dz == 2));
                    assertTrue(p.y >= last.y && p.y <= last.y + 1);
                    if (p.y > last.y) {
                        assertEquals(1, p.depth);
                        treads++;
                    }
                }
                for (int x = p.x; x < p.x + p.width; x++) for (int z = p.z; z < p.z + p.depth; z++) {
                    assertFalse(headroom.contains(pos(x, p.y, z)));
                    headroom.add(pos(x, p.y + 1, z));
                    headroom.add(pos(x, p.y + 2, z));
                }
                last = p;
            }
            assertEquals(rise, treads);
            assertEquals(72, last.x);
            assertEquals(85, last.z);
            assertEquals(80 + rise, last.y);
            assertEquals(r.bottom, r.landing(1));
            assertTrue(r.jump(r.bottom));
            while (r.jump(r.landing(1))) assertTrue(r.current().y >= 80);
            assertSame(last, r.current());
            while (r.jump(r.landing(-1))) assertTrue(r.returning);
            assertEquals(0, r.index);
            for (boolean reverse : new boolean[] { false, true }) {
                r.inspectDown = reverse;
                Set<Pos> seen = new HashSet<>();
                AtomicInteger reads = new AtomicInteger();
                Result check = CampusPassage.inspect(service, p -> {
                    reads.incrementAndGet();
                    seen.add(p);
                    return 0;
                });
                assertEquals(State.CLEAR, check.state);
                assertEquals(reverse ? 0 : r.path.size() - 1, check.step);
                assertTrue(reads.get() <= 1024);
                assertEquals(headroom, seen);
            }
        }
    }

    @Test
    public void liveChecksInTravelOrderRejectALowBeamOnEitherSideOfTheTurn() {
        for (Entry entry : new Entry[] { Entry.D6, Entry.F6 }) {
            CampusService service = select(4, entry, DOOR);
            Route r = service.route;
            Part landing = r.path.get(r.top).part;
            Pos high = pos(landing.x + 1, landing.y + 2, landing.z);
            Part first = r.path.get(r.bottom + 1).part;
            Pos low = pos(first.x, first.y + 1, first.z);
            assertTrue(r.headroom(r.top, high));
            assertFalse(r.headroom(r.top, pos(landing.x, 82, landing.z)));
            assertFalse(r.headroom(r.bottom + 1, pos(first.x, first.y + 1, first.z + 1)));
            for (boolean reverse : new boolean[] { false, true }) {
                r.inspectDown = reverse;
                Result hit = CampusPassage
                    .inspect(service, p -> p.equals(high) || p.equals(low) ? Cell.BLOCK.ordinal() : 0);
                assertEquals(State.BLOCKED, hit.state);
                assertEquals(reverse ? high : low, hit.point);
                for (Cell c : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED }) assertEquals(
                    State.GAP,
                    CampusPassage.inspect(service, p -> p.equals(high) ? c.ordinal() : 0).state);
                assertEquals(State.CLEAR, CampusPassage.inspect(service, p -> 0).state);
            }
            Survey obstruction = Survey.capture(high, high, p -> Cell.GLASS);
            CampusService closed = select(4, entry, obstruction);
            assertFalse(closed.route.arrived());
            assertEquals("stairBlocked", closed.route.issue);
            assertSame(CampusPassage.RESCAN, CampusPassage.inspect(closed, p -> { throw new AssertionError(); }));
        }
    }

    @Test
    public void protectedLineKeepsBothSideExitsConnectedWithoutCrossingEitherHatch() {
        Pos gt = pos(71, 81, 87);
        int active = MachineFaces.encode(Cell.ACTIVE, SOUTH, WEST);
        Survey scan = Survey.begin(pos(70, 80, 79), pos(77, 84, 88))
            .sample(p -> p.equals(gt) ? active : 0, 400);
        for (Entry side : new Entry[] { Entry.D6, Entry.F6 }) {
            CampusService service = select(4, side, scan);
            Route r = service.route;
            assertTrue(r.arrived());
            assertSame(side, r.exit());
            CampusWalk walk = r.gallery();
            assertTrue(walk.bridge);
            assertSame(side, walk.entry);
            Part end = r.path.get(r.path.size() - 1).part;
            assertEquals(83, end.z);
            assertEquals(end.x, walk.current().x);
            assertEquals(end.z, walk.current().z);
            assertEquals(end.y, walk.current().y);
            assertEquals(84, end.y);
            assertFalse(walk.direct.path.get(1).blocked);
            assertEquals(82, walk.direct.path.get(1).part.z);
            assertTrue(walk.detour.obstruction >= 0);
            for (CampusWalk.Route gallery : new CampusWalk.Route[] { walk.direct, walk.detour }) {
                for (Step step : gallery.path) {
                    assertFalse(step.part.meets(57, 85, 2, 2));
                    assertFalse(step.part.meets(85, 85, 2, 2));
                }
            }
            assertEquals(State.CLEAR, CampusPassage.inspect(service, p -> p.equals(gt) ? active : 0).state);
            r.inspectDown = true;
            assertEquals(
                State.BLOCKED,
                CampusPassage.inspect(
                    service,
                    p -> p.equals(gt) ? active : p.equals(pos(end.x, 86, end.z)) ? Cell.BLOCK.ordinal() : 0).state);
        }
    }

    @Test
    public void staleMachineAndUnrelatedSurveyCannotAuthoriseTheWalk() {
        Pos gt = pos(76, 81, 88);
        int active = MachineFaces.encode(Cell.ACTIVE, SOUTH, WEST);
        Survey scan = Survey.begin(pos(70, 80, 79), pos(77, 84, 88))
            .sample(p -> p.equals(gt) ? active : 0, 400);
        CampusService service = select(4, Entry.F6, scan);
        assertTrue(service.route.arrived());
        assertEquals(State.CLEAR, CampusPassage.inspect(service, p -> p.equals(gt) ? active : 0).state);
        assertSame(CampusPassage.RESCAN, CampusPassage.inspect(service, p -> 0));
        Survey other = Survey.capture(pos(12, 80, 12), pos(25, 85, 21), p -> Cell.AIR);
        CampusService off = select(4, Entry.D6, other);
        assertSame(CampusPassage.RESCAN, CampusPassage.inspect(off, p -> { throw new AssertionError(); }));
        assertNull(CampusAscent.select(plan(4), DOOR, SiteReservations.EMPTY, 30, 0, 1, Entry.D6));
        assertNull(select(4, Entry.E6, DOOR));
        assertNull(select(17, Entry.F6, DOOR));
    }

    @Test
    public void aStairReplyCannotNameTheWrongHeightOrTheOppositeEndpoint() {
        Route r = select(4, Entry.D6, DOOR).route;
        PacketBuffer in = new PacketBuffer(Unpooled.buffer());
        try {
            in.writeByte(State.CLEAR.ordinal());
            in.writeByte(0);
            assertSame(CampusPassage.RESCAN, CampusPassageSync.read(in, r, 0));
            in.readerIndex(0);
            r.inspectDown = true;
            assertEquals(State.CLEAR, CampusPassageSync.read(in, r, 0).state);
            in.clear();
            Part p = r.path.get(r.top).part;
            in.writeByte(State.BLOCKED.ordinal());
            in.writeByte(r.top);
            in.writeInt(ORIGIN.west + p.x);
            in.writeByte(p.y + 2);
            in.writeInt(ORIGIN.north + p.z);
            assertEquals(State.BLOCKED, CampusPassageSync.read(in, r, 0).state);
            in.readerIndex(0);
            in.setByte(6, 82);
            assertSame(CampusPassage.RESCAN, CampusPassageSync.read(in, r, 0));
        } finally {
            in.release();
        }
    }

    @Test
    public void serviceAndUpperDoorsShareOneTurnAndOneBoundedRead() {
        for (int height : new int[] { 3, 4, 16 }) for (int destination = 0; destination <= 2; destination++) {
            CampusJourney j = CampusJourney.select(select(height, Entry.D6, DOOR), 2, destination);
            for (int side = 0; side < 2; side++) {
                CampusJourney.Path path = j.paths[side];
                assertTrue("missing path " + destination + " via " + side, path != null);
                Part turn = path.step(path.joint).part;
                assertEquals(side == 0 ? 57 : 85, turn.x);
                assertEquals(83, turn.z);
                assertEquals(path.walk.route.door, path.end - path.joint);
                Set<Pos> cells = new HashSet<>();
                for (int i = 0; i <= path.end; i++) {
                    Part p = path.step(i).part;
                    if (i >= path.joint) {
                        assertFalse(p.meets(57, 85, 2, 2));
                        assertFalse(p.meets(85, 85, 2, 2));
                        if (i > 0) {
                            Part before = path.step(i - 1).part;
                            assertEquals(1, Math.abs(before.x - p.x) + Math.abs(before.z - p.z));
                            assertEquals(before.y, p.y);
                        }
                    }
                    for (int x = p.x; x < p.x + p.width; x++) for (int z = p.z; z < p.z + p.depth; z++)
                        for (int dy = 1; dy <= 2; dy++) cells.add(pos(x, p.y + dy, z));
                }
                int k = 0;
                while (k < path.end) k = path.landmark(k, 1);
                assertEquals(path.end, k);
                while (k > 0) k = path.landmark(k, -1);
                assertEquals(0, k);
                for (int flags : new int[] { side, side | 2 }) {
                    Set<Pos> reads = new HashSet<>();
                    Result[] actual = j.inspect(flags, p -> {
                        assertTrue(reads.add(p));
                        return 0;
                    });
                    assertTrue(reads.size() <= 1024);
                    assertTrue(reads.containsAll(cells));
                    assertEquals(State.CLEAR, actual[side].state);
                    assertEquals(flags >= 2 ? 0 : path.end, actual[side].step);
                    if (actual[1 - side] == null) assertEquals(1024, reads.size());
                }
            }
        }
    }

    @Test
    public void eachDirectionFindsItsOwnFirstStopWithoutBorrowingAnEarlierAnswer() {
        Pos gt = pos(71, 81, 87);
        int active = MachineFaces.encode(Cell.ACTIVE, SOUTH, WEST);
        Survey scan = Survey.begin(pos(70, 80, 79), pos(77, 84, 88))
            .sample(p -> p.equals(gt) ? active : 0, 400);
        CampusJourney j = CampusJourney.select(select(4, Entry.D6, scan), 2, CampusJourney.NORTH);
        assertNull(j.inspect(0, p -> 0));
        Pos beam = pos(57, 86, 77), door = pos(42, 85, 71);
        for (int flags : new int[] { 0, 2 }) {
            Result[] pair = j.inspect(
                flags,
                p -> p.equals(gt) ? active : p.equals(beam) || p.equals(door) ? Cell.BLOCK.ordinal() : 0);
            assertEquals(flags == 0 ? beam : door, pair[0].point);
            assertEquals(door, pair[1].point);
            for (Cell c : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED }) {
                Result[] closed = j.inspect(flags, p -> p.equals(gt) ? active : p.equals(beam) ? c.ordinal() : 0);
                assertEquals(State.GAP, closed[0].state);
                assertEquals(beam, closed[0].point);
                assertEquals(State.CLEAR, closed[1].state);
            }
            assertEquals(State.CLEAR, j.inspect(flags, p -> p.equals(gt) ? active : 0)[0].state);
        }
        assertNull(CampusJourney.select(j.street, 1, 0));
        assertNull(CampusJourney.select(j.street, 2, 3));
    }

    @Test
    public void journeyWireRejectsExtraFieldsForgedStopsAndPartialSuccess() {
        CampusJourney j = CampusJourney.select(select(4, Entry.D6, DOOR), 2, CampusJourney.NORTH);
        PacketBuffer in = new PacketBuffer(Unpooled.buffer());
        try {
            in.writeByte(0);
            in.writeLong(8);
            in.writeInt(7);
            in.writeInt(1);
            in.writeByte(30);
            in.writeByte(0);
            in.writeShort(2);
            in.writeByte(3);
            in.writeInt(0);
            assertEquals(26, in.readableBytes());
            assertEquals(0, CampusPassageSync.decode(CampusPassageSync.JOURNEY, in).destination);
            in.setByte(0, CampusJourney.FLOOR | CampusJourney.WEST);
            in.readerIndex(0);
            CampusPassageSync.Request floor = CampusPassageSync.decode(CampusPassageSync.JOURNEY, in);
            assertTrue(floor.footing);
            assertEquals(CampusJourney.WEST, floor.destination);
            in.setByte(0, 0);
            for (int offset : new int[] { 0, 19, 21, 25 }) {
                int before = in.getUnsignedByte(offset);
                in.setByte(offset, 255);
                in.readerIndex(0);
                assertNull(CampusPassageSync.decode(CampusPassageSync.JOURNEY, in));
                in.setByte(offset, before);
            }
            in.readerIndex(0);
            in.writeByte(0);
            assertNull(CampusPassageSync.decode(CampusPassageSync.JOURNEY, in));
            in.clear();
            Result[] pair = j.inspect(0, p -> p.equals(pos(42, 85, 71)) ? Cell.BLOCK.ordinal() : 0);
            CampusJourney.write(in, pair);
            assertEquals(24, in.readableBytes());
            j.receive(in);
            assertEquals(pair[0].point, j.readings[0].point);
            assertEquals(pair[1].point, j.readings[1].point);
            in.readerIndex(0);
            in.setByte(19, 82);
            j.receive(in);
            assertSame(CampusPassage.RESCAN, j.readings[0]);
            in.clear();
            CampusJourney.write(in, j.inspect(0, p -> 0));
            in.writerIndex(in.writerIndex() - 1);
            j.receive(in);
            assertSame(CampusPassage.RESCAN, j.readings[0]);
            in.clear();
            CampusJourney.write(in, j.inspect(0, p -> 0));
            j.reverse = true;
            j.receive(in);
            assertSame(CampusPassage.RESCAN, j.readings[0]);
        } finally {
            in.release();
        }
    }

    @Test
    public void floorPassAgreesWithTheManualGuideInBothDirectionsAndRejectsMissingPads() {
        for (int rise = 4; rise <= 8; rise++) {
            CampusJourney j = CampusJourney.select(select(rise, Entry.D6, DOOR), 2, CampusJourney.GREENHOUSE);
            j.floor = true;
            Map<Pos, Cell> installed = new HashMap<>();
            for (int side = 0; side < 2; side++) {
                int x = side == 0 ? 50 : 82;
                Survey page = Survey.capture(pos(x, 79, 82), pos(x + 11, 82 + rise, 94), p -> Cell.AIR);
                CampusFlight flight = new CampusFlight(
                    plan(rise),
                    page,
                    new CampusFlight.Choice(side == 1, PlatformDraft.Finish.COBBLE));
                int stairs = 0;
                for (CampusFlight.Point point : flight.points) {
                    installed.put(point.pos, point.target);
                    if (point.stair()) stairs++;
                }
                assertEquals(2 * rise, stairs);
            }
            for (int flags = 0; flags < 4; flags++) {
                int side = flags & 1;
                CampusJourney.Path path = j.paths[side];
                Result[] all = j.inspect(
                    flags,
                    p -> installed.getOrDefault(p, Cell.BRICK)
                        .ordinal());
                assertEquals(State.CLEAR, all[0].state);
                assertEquals(State.CLEAR, all[1].state);
                Part p = path.step(path.rise.route.bottom + 1).part;
                Pos first = pos(p.x + 1, p.y, p.z);
                assertEquals(Cell.STEPS_SOUTH, installed.get(first));
                Result wrong = j.inspect(
                    flags,
                    v -> v.equals(first) ? Cell.STEPS_NORTH.ordinal()
                        : installed.getOrDefault(v, Cell.BRICK)
                            .ordinal())[side];
                assertEquals(State.BLOCKED, wrong.state);
                assertEquals(first, wrong.point);
                Part at = path.step(path.end).part;
                Pos hole = pos(at.x, at.y, at.z);
                for (Cell bad : new Cell[] { Cell.AIR, Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.HEDGE }) {
                    Result stop = j.inspect(
                        flags,
                        v -> v.equals(hole) ? bad.ordinal()
                            : installed.getOrDefault(v, Cell.BRICK)
                                .ordinal())[side];
                    assertEquals(CampusPassage.gap(bad) ? State.GAP : State.BLOCKED, stop.state);
                    assertEquals(hole, stop.point);
                    assertTrue(path.contains(stop.step, hole, true));
                    assertFalse(path.contains(stop.step, hole, false));
                }
            }
        }
    }

    private CampusSpan crossing() {
        CampusPlan zero = CampusPlan.start(new Pos(0, -1, 80, -1));
        Survey door = Survey.capture(
            new Pos(0, zero.west + 49, 80, zero.north + 123),
            new Pos(0, zero.west + 68, 83, zero.north + 142),
            p -> Cell.AIR);
        CampusPlan plan = zero.attach(door, "Mill", plan(4).floors);
        CampusService service = CampusAscent.select(plan, door, SiteReservations.EMPTY, 30, 0, 2, Entry.D6);
        return CampusSpan.design(CampusJourney.select(service, 2, CampusJourney.NORTH), 0);
    }

    @Test
    public void upperFloorsDeduplicateCornersAcrossZeroAndCreditOneHalfOfARow() {
        CampusSpan span = crossing();
        Pos laid = new Pos(0, -23, 84, 0);
        Set<Pos> seen = new HashSet<>();
        span.bill = span.inspect(p -> {
            assertTrue(seen.add(p));
            return p.equals(laid) ? Cell.GLASS.ordinal() : 0;
        });
        assertEquals(State.CLEAR, span.bill.state);
        assertEquals(span.pads.size() * 3, seen.size());
        assertTrue(seen.contains(laid));
        assertTrue(seen.contains(new Pos(0, -23, 84, -1)));
        int d6 = 48, d5 = 39, kept = 0;
        for (int i = 0; i < span.pads.size(); i++) {
            CampusSpan.Pad pad = span.pads.get(i);
            if (!span.bill.missing(i)) {
                kept++;
                assertEquals(laid, pad.pos);
            }
        }
        assertEquals(1, kept);
        assertEquals(9, new CampusSpan.Guide(span, d6, 0).gaps.cardinality());
        assertEquals(36, new CampusSpan.Guide(span, d5, 0).gaps.cardinality());
        assertEquals(d5, span.pads.get(span.next(d5, -1)).sector);
        assertTrue(span.approved(span.bill, d5));
        assertFalse(span.approved(span.bill, 80));
        assertFalse(span.approved(span.inspect(p -> 0), d5));
        assertFalse(span.approved(span.inspect(p -> p.equals(laid) ? Cell.BRICK.ordinal() : 0), d5));
        assertFalse(span.approved(span.inspect(p -> p.equals(new Pos(0, -23, 86, 0)) ? 1 : 0), d5));
    }

    @Test
    public void allUpperDoorsStayInBudgetAndKeepTheHatchesOpen() {
        for (int destination = 0; destination <= 2; destination++) for (int side = 0; side <= 1; side++) {
            CampusJourney j = CampusJourney.select(select(4, Entry.D6, DOOR), 2, destination);
            CampusSpan span = CampusSpan.design(j, side);
            assertTrue(span != null);
            Map<Pos, Cell> installed = new HashMap<>();
            for (CampusSpan.Pad pad : span.pads) {
                assertNull(installed.put(pad.pos, pad.target));
                assertTrue(j.paths[side].contains(pad.step, pad.pos, true));
            }
            for (int x : new int[] { 57, 58, 85, 86 })
                for (int z : new int[] { 85, 86 }) assertFalse(installed.containsKey(pos(x, 84, z)));
            Set<Pos> seen = new HashSet<>();
            span.bill = span.inspect(p -> {
                assertTrue(seen.add(p));
                return installed.getOrDefault(p, Cell.AIR)
                    .ordinal();
            });
            assertTrue(seen.size() <= 1024);
            assertEquals(State.CLEAR, span.bill.state);
            assertEquals(-1, span.next(-1, -1));
            assertFalse(span.approved(span.bill, -1));
            for (Cell denied : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.BLOCK }) {
                for (int height = 0; height <= 2; height++) {
                    Pos bad = span.pads.get(7)
                        .at(height);
                    CampusSpan.Bill stop = span.inspect(p -> p.equals(bad) ? denied.ordinal() : 0);
                    assertEquals(denied == Cell.BLOCK ? State.BLOCKED : State.GAP, stop.state);
                    assertEquals(7, stop.stop);
                    assertEquals(height, stop.height);
                    assertFalse(stop.missing(0));
                }
            }
        }
    }

    @Test
    public void aManualGuideAcceptsOnlyItsOwnNewBlocksAndWatchesTheOtherSector() {
        CampusSpan span = crossing();
        span.bill = span.inspect(p -> 0);
        int first = span.next(48, -1);
        CampusSpan.Pad p = span.pads.get(first);
        CampusSpan.Pad remote = span.pads.get(span.next(39, -1));
        CampusSpan.Guide guide = new CampusSpan.Guide(span, 48, first);
        assertEquals(10, guide.gaps.cardinality());
        assertTrue(guide.refresh(q -> q.equals(p.pos) ? p.target : Cell.AIR));
        assertEquals(9, guide.gaps.cardinality());
        assertFalse(guide.refresh(q -> Cell.AIR));
        assertFalse(guide.refresh(q -> q.equals(p.pos) ? p.target : q.equals(remote.pos) ? remote.target : Cell.AIR));
        assertFalse(guide.refresh(q -> q.equals(p.pos) ? p.target : q.equals(remote.at(2)) ? Cell.UNKNOWN : Cell.AIR));
        assertFalse(guide.refresh(q -> q.equals(p.pos) ? Cell.QUARTZ : Cell.AIR));
        assertTrue(span.bill.missing(first));
    }

    @Test
    public void theEdgeFollowsOnlyTouchingPadsIncludingAcrossTheZeroSeam() {
        CampusSpan span = crossing();
        Pos laid = new Pos(0, -23, 84, 0);
        int start = 39;
        span.bill = span.inspect(p -> 0);
        CampusSpan.Guide empty = new CampusSpan.Guide(span, start, span.next(start, -1));
        assertTrue(empty.refresh(p -> Cell.AIR));
        assertTrue(empty.edges.isEmpty());
        span.bill = span.inspect(p -> p.equals(laid) ? Cell.BRICK.ordinal() : 0);
        CampusSpan.Guide guide = new CampusSpan.Guide(span, start, span.next(start, -1));
        assertTrue(guide.refresh(p -> p.equals(laid) ? Cell.BRICK : Cell.AIR));
        assertEquals(1, guide.edges.cardinality());
        int i = guide.edges.nextSetBit(0);
        CampusSpan.Pad gap = span.pads.get(i);
        assertEquals(new Pos(0, -23, 84, -1), gap.pos);
        assertEquals(laid, span.pads.get(guide.contact(i)).pos);
        assertTrue(guide.refresh(p -> p.equals(laid) ? Cell.BRICK : p.equals(gap.pos) ? gap.target : Cell.AIR));
        assertEquals(2, guide.edges.cardinality());
        assertEquals(35, guide.gaps.cardinality());
        assertFalse(guide.edges.get(i));
        for (int j = guide.edges.nextSetBit(0); j >= 0; j = guide.edges.nextSetBit(j + 1))
            assertEquals(i, guide.contact(j));
        assertFalse(guide.refresh(p -> p.equals(gap.pos) ? gap.target : Cell.AIR));
    }

    @Test
    public void anUpperReservationClosesOnlyItsArcAndAChangedAnchorVoidsTheQuote() {
        Pos pin = pos(57, 80, 77);
        PlatformDraft area = PlatformDraft.decode(new int[] { 1, 0, pin.x, pin.y, pin.z, 1, 1 });
        SiteReservations sites = SiteReservations.EMPTY.with(area, false);
        CampusService street = CampusPassage.street(plan(4), DOOR, sites, 30, 0);
        CampusJourney j = CampusJourney.select(street, 2, CampusJourney.NORTH);
        assertNull(CampusSpan.design(j, 0));
        assertTrue(CampusSpan.design(j, 1) != null);

        Pos gt = pos(71, 81, 87);
        int active = MachineFaces.encode(Cell.ACTIVE, SOUTH, WEST);
        Survey scan = Survey.begin(pos(70, 80, 79), pos(77, 84, 88))
            .sample(p -> p.equals(gt) ? active : 0, 400);
        CampusSpan span = CampusSpan.design(CampusJourney.select(select(4, Entry.D6, scan), 2, CampusJourney.NORTH), 0);
        assertSame(CampusSpan.RESCAN, span.inspect(p -> 0));
        assertEquals(State.CLEAR, span.inspect(p -> p.equals(gt) ? active : 0).state);
    }

    @Test
    public void stairAndRingJointsUseTheChosenFinishOnBothSides() {
        CampusJourney j = crossing().journey;
        for (int side = 0; side < 2; side++) for (PlatformDraft.Finish f : PlatformDraft.Finish.values()) {
            CampusSpan span = CampusSpan.design(j, side, f);
            int x = (side == 0 ? 57 : 85) - 80;
            int shared = 0;
            span.bill = span.inspect(p -> p.x == x && p.y == 84 && p.z == 3 ? Cell.PAVING.ordinal() : 0);
            for (int i = 0; i < span.pads.size(); i++) {
                CampusSpan.Pad pad = span.pads.get(i);
                if (pad.pos.x >= x && pad.pos.x <= x + 1 && pad.pos.z >= -20 && pad.pos.z <= 4) {
                    assertSame(f.cell, pad.target);
                    shared++;
                }
                if (!span.bill.missing(i)) assertEquals(f != PlatformDraft.Finish.COBBLE, span.mixed(i));
            }
            assertTrue(shared >= 10);
        }
    }

    @Test
    public void spanWireBindsTheDoorSideAndPriorReviewAndRejectsPartialMasks() {
        CampusSpan span = crossing();
        PacketBuffer in = new PacketBuffer(Unpooled.buffer());
        try {
            in.writeByte(48);
            in.writeByte(0);
            in.writeLong(8);
            in.writeInt(7);
            in.writeInt(1);
            in.writeByte(30);
            in.writeByte(0);
            in.writeShort(2);
            in.writeByte(0);
            in.writeInt(0);
            int quote = CampusPassageSync.SPAN, show = CampusPassageSync.SHOW_SPAN;
            in.readerIndex(1);
            CampusPassageSync.Request prior = CampusPassageSync.decode(quote, in);
            assertTrue(prior.span);
            in.readerIndex(0);
            assertNull(CampusPassageSync.decode(show, in));
            in.setInt(10, 8);
            in.setInt(23, 7);
            in.readerIndex(0);
            assertTrue(
                CampusPassageSync.decode(show, in)
                    .matches(prior));
            in.setByte(1, 32);
            in.readerIndex(0);
            CampusPassageSync.Request quartz = CampusPassageSync.decode(show, in);
            assertSame(PlatformDraft.Finish.QUARTZ, quartz.finish);
            assertFalse(quartz.matches(prior));
            in.setByte(1, 48);
            in.readerIndex(0);
            assertNull(CampusPassageSync.decode(show, in));
            in.setByte(1, 0);
            for (int offset : new int[] { 1, 22 }) {
                in.setByte(offset, 1);
                in.readerIndex(0);
                assertFalse(
                    CampusPassageSync.decode(show, in)
                        .matches(prior));
                in.setByte(offset, 0);
            }
            for (int offset : new int[] { 0, 1, 22 }) {
                in.setByte(offset, 81);
                in.readerIndex(0);
                assertNull(CampusPassageSync.decode(show, in));
                in.setByte(offset, 0);
            }
            in.clear();
            span.bill = span.inspect(p -> 0);
            span.bill.write(in);
            assertTrue(
                span.read(in)
                    .same(span.bill));
            in.readerIndex(0);
            in.setByte(2, Cell.PRIVATE.ordinal());
            assertSame(CampusSpan.RESCAN, span.read(in));
            in.setByte(2, 0);
            in.readerIndex(0);
            in.writerIndex(in.writerIndex() - 1);
            assertSame(CampusSpan.RESCAN, span.read(in));
            in.clear();
            span.inspect(p -> Cell.PRIVATE.ordinal())
                .write(in);
            assertEquals(State.GAP, span.read(in).state);
            in.readerIndex(0);
            in.setShort(1, span.pads.size() * 3);
            assertSame(CampusSpan.RESCAN, span.read(in));
        } finally {
            in.release();
        }
    }

    @Test
    public void streetBillStopsAtTheLowerLandingAndKeepsBothHatchesOpen() {
        CampusJourney journey = crossing().journey;
        for (int side = 0; side < 2; side++) {
            CampusSpan street = CampusSpan.design(journey, side, PlatformDraft.Finish.BRICK, true);
            CampusJourney.Path path = journey.paths[side];
            CampusPlan plan = journey.street.layout.plan;
            Set<Pos> expected = new HashSet<>();
            for (int n = 0; n <= path.rise.route.bottom; n++) {
                Part pad = path.step(n).part;
                for (int x = pad.x; x <= pad.x + 1; x++) for (int z = pad.z; z <= pad.z + 1; z++)
                    expected.add(new Pos(plan.dimension, plan.west + x, 80, plan.north + z));
            }
            assertTrue(street.lower && street.sectors.size() > 2);
            assertEquals(expected.size(), street.pads.size());
            int shared = 0;
            for (CampusSpan.Pad pad : street.pads) {
                assertTrue(expected.remove(pad.pos));
                assertTrue(path.contains(pad.step, pad.pos, true));
                for (boolean east : new boolean[] { true, false }) assertFalse(
                    CampusService.hatch(east, 80)
                        .meets(pad.pos.x - plan.west, pad.pos.z - plan.north, 1, 1));
                if (pad.shared) {
                    shared++;
                    assertSame(Cell.BRICK, pad.target);
                }
            }
            assertEquals(20, shared);
            Set<Pos> seen = new HashSet<>();
            CampusSpan.Pad door = street.pads.get(0), landing = street.pads.get(street.pads.size() - 1);
            street.bill = street.inspect(p -> {
                assertTrue(seen.add(p));
                return p.equals(landing.pos) ? Cell.GLASS.ordinal() : 0;
            });
            assertEquals(3 * street.pads.size(), seen.size());
            assertTrue(seen.size() <= CampusJourney.LIMIT);
            assertTrue(street.mixed(street.pads.size() - 1));
            assertTrue(street.approved(street.bill, door.sector));
            CampusSpan.Guide guide = new CampusSpan.Guide(street, door.sector, 0);
            assertTrue(guide.refresh(p -> p.equals(landing.pos) ? Cell.GLASS : Cell.AIR));
            assertTrue(guide.gaps.get(0));
            assertTrue(guide.gaps.cardinality() < street.pads.size() - 1);
            assertFalse(
                guide.refresh(
                    p -> p.equals(landing.pos) ? Cell.GLASS : p.equals(landing.at(2)) ? Cell.BLOCK : Cell.AIR));
            for (Cell c : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED, Cell.BLOCK }) {
                CampusSpan.Bill altered = street.inspect(p -> p.equals(landing.at(1)) ? c.ordinal() : 0);
                assertEquals(c == Cell.BLOCK ? State.BLOCKED : State.GAP, altered.state);
                assertEquals(1, altered.height);
                assertFalse(street.approved(altered, door.sector));
            }
        }
    }

    @Test
    public void doorToDoorReconcilesTwentyLowerAndFourUpperTilesAndTheirHeadroom() {
        for (int side = 0; side < 2; side++) {
            CampusJourney journey = CampusJourney
                .select(select(4, Entry.D6, DOOR), 2, side == 0 ? CampusJourney.NORTH : CampusJourney.GREENHOUSE);
            CampusSpan upper = CampusSpan.design(journey, side);
            CampusSpan street = CampusSpan.design(journey, side, upper.finish, true);
            assertNull(CampusJoint.design(street, true));
            CampusJoint top = CampusJoint.design(upper, true);
            int merged = top.checks.size() + 3 * (street.pads.size() - 20);
            CampusJoint all = CampusJoint.design(upper, true, true);
            if (side == 1) {
                assertEquals(1100, merged);
                assertNull(all);
                top = CampusJoint.design(upper, false);
                all = CampusJoint.design(upper, false, true);
                CampusSpan tail = CampusSpan.design(journey, side, upper.finish, false, true);
                assertNull(CampusJoint.design(tail, true));
                Set<Pos> first = new HashSet<>();
                for (CampusFlight.Point point : all.checks) first.add(point.pos);
                tail.bill = tail.inspect(p -> 0);
                CampusSpan.Guide second = new CampusSpan.Guide(tail, -1, tail.next(-1, -1));
                assertTrue(second.refresh(p -> Cell.AIR));
                assertTrue(second.gaps.cardinality() > 0);
                assertEquals(merged, all.checks.size() + 3 * second.gaps.cardinality());
                for (int i = 0; i < tail.pads.size(); i++) {
                    CampusSpan.Pad pad = tail.pads.get(i);
                    assertEquals(first.contains(pad.pos), pad.previous);
                    assertEquals(!pad.previous, second.gaps.get(i));
                    assertEquals(!pad.previous, tail.sectors.contains(pad.sector));
                }
                assertFalse(tail.approved(tail.bill, upper.sectors.get(0)));
                Pos seam = tail.pads.get(0)
                    .at(1);
                assertFalse(second.refresh(p -> p.equals(seam) ? Cell.BLOCK : Cell.AIR));
                assertEquals(State.GAP, tail.inspect(p -> p.equals(seam) ? Cell.UNKNOWN.ordinal() : 0).state);
            }
            assertTrue(all != null && all.through);
            assertEquals(24, all.seam);
            assertEquals(top.checks.size() + 3 * (street.pads.size() - 20), all.checks.size());
            assertTrue(all.checks.size() < CampusJourney.LIMIT);
            Map<Pos, Cell> base = jointBase(all);
            Set<Pos> seen = new HashSet<>();
            all.report = all.inspect(p -> {
                assertTrue(seen.add(p));
                return base.getOrDefault(p, Cell.AIR)
                    .ordinal();
            });
            assertTrue(all.report.faults.isEmpty());
            assertEquals(8, all.report.seamDone);
            assertEquals(8, all.report.installed);
            assertEquals(street.pads.get(0).pos, all.checks.get(all.report.gaps.nextSetBit(0)).pos);
            assertEquals(
                top.inspect(
                    p -> base.getOrDefault(p, Cell.AIR)
                        .ordinal()).gaps.cardinality()
                    + street.pads.size()
                    - 20,
                all.report.gaps.cardinality());
            assertPhases(all, street);
            CampusJointPin pin = CampusJointPin.of(all, 0);
            CampusPlan plan = journey.street.layout.plan;
            NBTTagCompound owner = new NBTTagCompound();
            assertTrue(ORIGIN.store(owner, plan));
            assertTrue(pin.remember(plan, owner));
            CampusJointPin restored = CampusJointPin.read(plan, owner);
            assertTrue(restored.through);
            assertEquals(0, restored.index(CampusJoint.design(upper, all.whole, true)));
            assertEquals(-1, restored.index(top));
            CampusJoint.Guide guide = new CampusJoint.Guide(all);
            assertTrue(guide.refresh(p -> base.getOrDefault(p, Cell.AIR)));
            Pos beam = street.pads.get(0)
                .at(2);
            base.put(beam, Cell.BLOCK);
            assertFalse(guide.refresh(p -> base.getOrDefault(p, Cell.AIR)));
            CampusJoint.Report changed = all.inspect(
                p -> base.getOrDefault(p, Cell.AIR)
                    .ordinal());
            assertFalse(changed.same(all.report));
            assertEquals(1, changed.faults.cardinality());
            assertEquals(-1, changed.need(upper.finish.cell));
            base.put(beam, Cell.PRIVATE);
            assertNull(
                all.inspect(
                    p -> base.getOrDefault(p, Cell.AIR)
                        .ordinal()));
        }
    }

    private static void assertPhases(CampusJoint route, CampusSpan street) {
        BitSet covered = new BitSet();
        JointBatch selection = null;
        int[] costs = new int[Cell.values().length];
        int installed = 0, cursor = 0;
        for (int phase = 0; phase < 3; phase++) {
            selection = JointBatch.select(route, cursor, JointBatch.Axis.PHASE, selection);
            assertEquals(phase, selection.key);
            assertFalse(covered.intersects(selection.gaps));
            covered.or(selection.gaps);
            if (phase == 0) {
                assertEquals(street.pads.size(), selection.gaps.cardinality() + selection.installed);
                assertEquals(6, selection.installed);
            }
            for (Cell type : Cell.values()) costs[type.ordinal()] += selection.need(type);
            installed += selection.installed;
            cursor = selection.gaps.nextSetBit(0);
            assertTrue(JointBatch.select(route, cursor, false, selection).gaps.get(cursor));
        }
        assertEquals(0, JointBatch.select(route, cursor, JointBatch.Axis.PHASE, selection).key);
        assertEquals(route.report.gaps, covered);
        assertEquals(route.report.installed, installed);
        for (Cell type : Cell.values()) assertEquals(route.report.need(type), costs[type.ordinal()]);
    }

    @Test
    public void streetAndThroughReviewsCannotBeSwappedWithTheirUpperCounterparts() {
        PacketBuffer in = new PacketBuffer(Unpooled.buffer());
        try {
            in.writeByte(-1);
            in.writeByte(0);
            in.writeLong(8);
            in.writeInt(7);
            in.writeInt(1);
            in.writeByte(30);
            in.writeByte(0);
            in.writeShort(2);
            in.writeByte(0);
            in.writeInt(0);
            in.readerIndex(1);
            CampusPassageSync.Request lower = CampusPassageSync.decode(CampusPassageSync.STREET, in);
            assertTrue(lower.street && lower.span && !lower.joint);
            in.readerIndex(1);
            CampusPassageSync.Request tail = CampusPassageSync.decode(CampusPassageSync.TAIL, in);
            assertTrue(tail.tail && !tail.street && tail.span && !tail.joint);
            in.readerIndex(1);
            assertFalse(CampusPassageSync.decode(CampusPassageSync.THROUGH, in).whole);
            in.setByte(1, 8);
            in.readerIndex(1);
            CampusPassageSync.Request all = CampusPassageSync.decode(CampusPassageSync.THROUGH, in);
            assertTrue(all.street && all.whole && all.joint);
            in.setInt(10, 8);
            in.setInt(23, 7);
            in.readerIndex(1);
            assertTrue(
                CampusPassageSync.decode(CampusPassageSync.SHOW_THROUGH, in)
                    .matches(all));
            in.readerIndex(1);
            assertFalse(
                CampusPassageSync.decode(CampusPassageSync.SHOW_JOINT, in)
                    .matches(all));
            in.setByte(1, 0);
            in.readerIndex(0);
            CampusPassageSync.Request second = CampusPassageSync.decode(CampusPassageSync.SHOW_TAIL, in);
            assertTrue(second.matches(tail));
            assertFalse(second.matches(lower));
            in.readerIndex(0);
            assertTrue(
                CampusPassageSync.decode(CampusPassageSync.SHOW_STREET, in)
                    .matches(lower));
            in.readerIndex(0);
            assertFalse(
                CampusPassageSync.decode(CampusPassageSync.SHOW_SPAN, in)
                    .matches(lower));
        } finally {
            in.release();
        }
    }

    private static Map<Pos, Cell> jointBase(CampusJoint joint) {
        Map<Pos, Cell> cells = new HashMap<>();
        for (CampusFlight.Point p : joint.flight.requirements()) {
            if (p.target == null) cells.put(p.pos, Cell.EARTH);
            else if (p.target != Cell.AIR) cells.put(p.pos, p.target);
        }
        return cells;
    }

    @Test
    public void combinedStairAndDeckBillsCountBothRowsOfTheTurnExactlyOnce() {
        int checked = 0;
        for (int rise = 4; rise <= 8; rise++)
            for (int side = 0; side < 2; side++) for (int door = 0; door < 3; door++) {
                CampusJourney j = CampusJourney.select(select(rise, Entry.D6, DOOR), 2, door);
                CampusSpan span = CampusSpan.design(j, side);
                CampusJoint local = CampusJoint.design(span, false);
                assertTrue("joint " + rise + "/" + side + "/" + door, local != null);
                for (boolean whole : new boolean[] { false, true }) {
                    CampusJoint joint = CampusJoint.design(span, whole);
                    if (joint == null) {
                        assertTrue(whole && span.pads.size() * 3 + local.flight.samples() - 12 >= 1024);
                        continue;
                    }
                    checked++;
                    Map<Pos, Cell> base = jointBase(joint);
                    Set<Pos> seen = new HashSet<>();
                    CampusJoint.Report bill = joint.inspect(p -> {
                        assertTrue(seen.add(p));
                        return base.getOrDefault(p, Cell.AIR)
                            .ordinal();
                    });
                    assertTrue(seen.size() < 1024);
                    assertEquals(4, joint.seam);
                    assertTrue(bill.faults.isEmpty());
                    assertEquals(2, bill.installed);
                    assertEquals(2, bill.seamDone);
                    assertEquals(rise + rise % 2, bill.need(Cell.STEPS_SOUTH));
                    assertEquals(rise - rise % 2, bill.need(Cell.STEPS_NORTH));
                    assertEquals(
                        joint.flight.points.size() + (whole ? span.pads.size() : 10) - 2,
                        bill.installed + bill.gaps.cardinality());
                    int count = 0;
                    for (Cell c : Cell.values()) count += bill.need(c);
                    assertEquals(bill.gaps.cardinality(), count);
                    for (CampusFlight.Point p : joint.checks) if (joint.priced(p)) {
                        base.put(p.pos, p.target);
                        for (int x : new int[] { 57, 58, 85, 86 })
                            for (int z : new int[] { 85, 86 }) assertFalse(pos(x, p.pos.y, z).equals(p.pos));
                        assertFalse(
                            p.pos.x >= ORIGIN.west + 64 && p.pos.x < ORIGIN.west + 80 && p.pos.z >= ORIGIN.north + 80);
                    }
                    CampusJoint.Report done = joint.inspect(
                        p -> base.getOrDefault(p, Cell.AIR)
                            .ordinal());
                    assertTrue(
                        done.actions()
                            .isEmpty());
                    assertEquals(4, done.seamDone);
                    assertEquals(count + 2, done.installed);
                    assertFalse(done.same(done));
                }
            }
        assertTrue(checked >= 45);
        for (int rise : new int[] { 3, 9, 16 }) assertNull(
            CampusJoint.design(CampusSpan.design(CampusJourney.select(select(rise, Entry.D6, DOOR), 2, 0), 0), false));
    }

    @Test
    public void allJointFaultsAreSelectableButOnlyWhenEveryDependencyIsVisible() {
        CampusJoint joint = CampusJoint.design(crossing(), true);
        Map<Pos, Cell> base = jointBase(joint);
        Pos support = new Pos(0, -23, 83, 3), landing = new Pos(0, -22, 84, 3), tread = new Pos(0, -25, 81, 7);
        assertSame(Cell.EARTH, base.remove(support));
        assertSame(Cell.PAVING, base.put(landing, Cell.QUARTZ));
        base.put(tread, Cell.STEPS_NORTH);
        Pos beam = new Pos(0, -23, 86, -1);
        base.put(beam, Cell.BLOCK);
        base.put(new Pos(0, -23, 82, 5), Cell.BLOCK);
        CampusJoint.Report r = joint.inspect(
            p -> base.getOrDefault(p, Cell.AIR)
                .ordinal());
        assertEquals(5, r.faults.cardinality());
        assertEquals(-1, r.need(Cell.PAVING));
        assertSame(r.faults, r.actions());
        Map<Pos, CampusDeck.Issue> issues = new HashMap<>();
        for (int i = r.faults.nextSetBit(0); i >= 0; i = r.faults.nextSetBit(i + 1)) {
            CampusFlight.Point q = joint.checks.get(i);
            issues.put(q.pos, q.conflict);
        }
        assertSame(CampusDeck.Issue.SUPPORT, issues.get(support));
        assertSame(CampusDeck.Issue.ANCHOR, issues.get(landing));
        assertSame(CampusDeck.Issue.STEP, issues.get(tread));
        assertSame(CampusDeck.Issue.HEIGHT, issues.get(beam));
        joint.report = r;
        CampusJoint.Guide marker = new CampusJoint.Guide(joint);
        assertTrue(marker.diagnostic);
        assertTrue(marker.refresh(p -> base.getOrDefault(p, Cell.AIR)));
        for (Cell hidden : new Cell[] { Cell.PRIVATE, Cell.UNSUPPORTED, Cell.UNKNOWN, Cell.ACTIVE, Cell.CABLE }) {
            assertNull(joint.inspect(p -> (p.equals(beam) ? hidden : base.getOrDefault(p, Cell.AIR)).ordinal()));
        }
        base.remove(beam);
        assertFalse(
            r.same(
                joint.inspect(
                    p -> base.getOrDefault(p, Cell.AIR)
                        .ordinal())));
        assertFalse(marker.refresh(p -> base.getOrDefault(p, Cell.AIR)));
    }

    @Test
    public void aJointGuideAdvancesOnlyOnItsOwnTargetsAndRevokesOnSupportLoss() {
        CampusJoint joint = CampusJoint.design(crossing(), false);
        Map<Pos, Cell> base = jointBase(joint);
        joint.report = joint.inspect(
            p -> base.getOrDefault(p, Cell.AIR)
                .ordinal());
        CampusJoint.Guide guide = new CampusJoint.Guide(joint);
        assertFalse(guide.diagnostic);
        int total = guide.remaining.cardinality();
        for (int i = guide.remaining.nextSetBit(0); i >= 0; i = guide.remaining.nextSetBit(i + 1)) {
            CampusFlight.Point cell = joint.checks.get(i);
            base.put(cell.pos, cell.target);
            assertTrue(guide.refresh(p -> base.getOrDefault(p, Cell.AIR)));
            assertEquals(--total, guide.remaining.cardinality());
            assertTrue(joint.report.gaps.get(i));
        }
        assertEquals(0, total);
        base.remove(new Pos(0, -23, 83, 3));
        assertFalse(guide.refresh(p -> base.getOrDefault(p, Cell.AIR)));
    }

    @Test
    public void groupsPartitionTheReviewedWalkWithoutRemovingAnyGuards() {
        CampusJoint joint = CampusJoint.design(crossing(), true);
        Map<Pos, Cell> base = jointBase(joint);
        joint.report = joint.inspect(
            p -> base.getOrDefault(p, Cell.AIR)
                .ordinal());
        int first = joint.report.gaps.nextSetBit(0);
        CampusPlan plan = joint.span.journey.street.layout.plan;
        for (boolean layer : new boolean[] { false, true }) {
            JointBatch batch = JointBatch.select(joint, first, layer, null);
            int initial = batch.key;
            Set<Integer> keys = new HashSet<>();
            BitSet union = new BitSet();
            int[] counts = new int[Cell.values().length];
            do {
                assertTrue(keys.add(batch.key));
                assertFalse(batch.gaps.isEmpty());
                assertFalse(union.intersects(batch.gaps));
                union.or(batch.gaps);
                for (Cell c : Cell.values()) counts[c.ordinal()] += batch.need(c);
                int installed = 0;
                for (int i = 0; i < joint.checks.size(); i++) {
                    CampusFlight.Point point = joint.checks.get(i);
                    Pos p = point.pos;
                    boolean matches = (layer ? p.y : plan.sector(p.x, p.z)) == batch.key;
                    assertEquals(matches && joint.report.gaps.get(i), batch.gaps.get(i));
                    if (matches && joint.priced(point) && !joint.report.gaps.get(i)) installed++;
                }
                assertEquals(installed, batch.installed);
                int at = batch.gaps.nextSetBit(0);
                assertTrue(JointBatch.select(joint, at, !layer, batch).gaps.get(at));
                batch = JointBatch.select(joint, at, layer, batch);
            } while (batch.key != initial);
            assertTrue(keys.size() > 1);
            assertEquals(joint.report.gaps, union);
            for (Cell c : Cell.values()) assertEquals(joint.report.need(c), counts[c.ordinal()]);
        }
        CampusJoint.Guide guide = new CampusJoint.Guide(joint);
        Pos support = new Pos(0, -23, 83, 3);
        base.remove(support);
        assertFalse(guide.refresh(p -> base.getOrDefault(p, Cell.AIR)));
        joint.report = joint.inspect(
            p -> base.getOrDefault(p, Cell.AIR)
                .ordinal());
        assertFalse(joint.report.faults.isEmpty());
        assertNull(JointBatch.select(joint, first, true, null));
    }

    @Test
    public void savedJointReturnsToAWorldCellWithFreshWorkEvenAfterRepair() {
        CampusJoint joint = CampusJoint.design(crossing(), true);
        CampusPlan plan = joint.span.journey.street.layout.plan;
        NBTTagCompound owner = new NBTTagCompound();
        CampusPlan zero = CampusPlan.start(new Pos(0, -1, 80, -1));
        assertTrue(zero.store(owner, plan));
        assertNull(CampusJointPin.read(plan, owner));
        CampusTrace.record(owner)
            .setIntArray(CampusBuild.KEY, new int[] { 54 });
        CampusTrace.record(owner)
            .setIntArray(CampusTrace.KEY, new int[] { 76 });
        Map<Pos, Cell> base = jointBase(joint);
        Pos tread = new Pos(0, -25, 81, 7);
        base.put(tread, Cell.STEPS_NORTH);
        joint.report = joint.inspect(
            p -> base.getOrDefault(p, Cell.AIR)
                .ordinal());
        int index = joint.report.faults.nextSetBit(0);
        assertEquals(tread, joint.checks.get(index).pos);
        assertNull(CampusJointPin.of(joint, joint.checks.size()));
        assertNull(CampusJointPin.of(joint, joint.report.gaps.nextSetBit(0)));
        CampusJointPin pin = CampusJointPin.of(joint, index);
        assertTrue(pin.remember(plan, owner));
        assertEquals(
            54,
            CampusTrace.record(owner)
                .getIntArray(CampusBuild.KEY)[0]);
        assertEquals(
            76,
            CampusTrace.record(owner)
                .getIntArray(CampusTrace.KEY)[0]);
        assertNull(CampusJointPin.read(plan, new NBTTagCompound()));
        CampusJointPin saved = CampusJointPin.read(plan, (NBTTagCompound) owner.copy());
        assertEquals(index, saved.index(joint));
        assertEquals(-1, saved.index(CampusJoint.design(crossing(), false)));
        assertEquals(-1, saved.index(CampusJoint.design(CampusSpan.design(joint.span.journey, 1), true)));
        assertEquals(
            -1,
            saved
                .index(CampusJoint.design(CampusSpan.design(joint.span.journey, 0, PlatformDraft.Finish.BRICK), true)));
        CampusJoint reopened = CampusJoint.design(crossing(), true);
        assertEquals(-1, saved.next(reopened));
        reopened.report = reopened.inspect(
            p -> base.getOrDefault(p, Cell.AIR)
                .ordinal());
        assertEquals(index, saved.next(reopened));
        base.put(tread, joint.checks.get(index).target);
        reopened.report = reopened.inspect(
            p -> base.getOrDefault(p, Cell.AIR)
                .ordinal());
        assertTrue(reopened.report.faults.isEmpty());
        assertFalse(reopened.report.same(joint.report));
        assertEquals(reopened.report.gaps.nextSetBit(index + 1), saved.next(reopened));
        assertTrue(saved.next(reopened) > index);
        CampusJointPin last = CampusJointPin.of(reopened, reopened.report.gaps.length() - 1);
        base.put(new Pos(0, -23, 83, 3), Cell.AIR);
        reopened.report = reopened.inspect(
            p -> base.getOrDefault(p, Cell.AIR)
                .ordinal());
        assertEquals(reopened.report.faults.nextSetBit(0), last.next(reopened));
        reopened.report = reopened.inspect(p -> Cell.UNKNOWN.ordinal());
        assertEquals(-1, saved.next(reopened));
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            saved.write(buffer);
            assertEquals(44, buffer.readableBytes());
            int[] data = CampusJointPin.readWords(buffer);
            assertEquals(
                index,
                CampusJointPin.decode(plan, data)
                    .index(joint));
            assertNull(CampusJointPin.readWords(buffer));
            for (int k = 0; k < data.length; k++) {
                int[] bad = data.clone();
                bad[k] = Integer.MAX_VALUE;
                assertNull(CampusJointPin.decode(plan, bad));
            }
            data[8] = plan.west;
            assertEquals(
                -1,
                CampusJointPin.decode(plan, data)
                    .index(joint));
        } finally {
            buffer.release();
        }
        CampusPlan newer = plan.attach(Survey.capture(tread, tread, p -> Cell.AIR), "Mill", plan.floors);
        assertNull(CampusJointPin.read(newer, owner));
        assertTrue(plan.store(owner, newer));
        assertFalse(pin.remember(plan, owner));
        assertFalse(
            CampusTrace.record(owner)
                .hasKey(CampusJointPin.KEY));
        CampusTrace.record(owner)
            .setString(CampusJointPin.KEY, "invalid");
        assertNull(CampusJointPin.read(newer, owner));
        assertTrue(newer.current(owner));
    }

    @Test
    public void jointPacketsBindScopeMaterialAndPriorAndRejectDamagedResponses() {
        CampusJoint joint = CampusJoint.design(crossing(), false);
        PacketBuffer in = new PacketBuffer(Unpooled.buffer());
        try {
            in.writeByte(0);
            in.writeLong(4);
            in.writeInt(2);
            in.writeInt(1);
            in.writeByte(30);
            in.writeByte(0);
            in.writeShort(2);
            in.writeByte(0);
            in.writeInt(0);
            int quote = CampusPassageSync.JOINT, show = CampusPassageSync.SHOW_JOINT;
            CampusPassageSync.Request prior = CampusPassageSync.decode(quote, in);
            assertTrue(prior.joint && !prior.whole);
            PacketBuffer mark = new PacketBuffer(Unpooled.buffer());
            try {
                mark.writeShort(55);
                mark.writeBytes(in, 0, 26);
                int save = CampusPassageSync.PIN_JOINT, resume = CampusPassageSync.RESUME_JOINT;
                CampusPassageSync.Request restore = CampusPassageSync.decode(resume, mark);
                assertTrue(restore.resume && restore.point == 55);
                mark.readerIndex(0);
                assertNull(CampusPassageSync.decode(save, mark));
                mark.setInt(11, 3);
                mark.setInt(24, 2);
                mark.readerIndex(0);
                CampusPassageSync.Request pin = CampusPassageSync.decode(save, mark);
                assertTrue(!pin.resume && pin.point == 55 && pin.matches(prior));
                mark.readerIndex(0);
                assertNull(CampusPassageSync.decode(resume, mark));
                mark.readerIndex(0);
                mark.setShort(0, 1023);
                assertNull(CampusPassageSync.decode(save, mark));
                mark.setShort(0, 55);
                mark.setIndex(0, 27);
                assertNull(CampusPassageSync.decode(save, mark));
                mark.setIndex(0, 28);
                mark.writeByte(0);
                assertNull(CampusPassageSync.decode(save, mark));
            } finally {
                mark.release();
            }
            in.readerIndex(0);
            assertNull(CampusPassageSync.decode(show, in));
            in.setInt(9, 3);
            in.setInt(22, 2);
            in.readerIndex(0);
            assertTrue(
                CampusPassageSync.decode(show, in)
                    .matches(prior));
            for (int alternate : new int[] { 8, 16, 1, 2 }) {
                in.setByte(0, alternate);
                in.readerIndex(0);
                assertFalse(
                    CampusPassageSync.decode(show, in)
                        .matches(prior));
            }
            for (int invalid : new int[] { 3, 4, 12, 48, 255 }) {
                in.setByte(0, invalid);
                in.readerIndex(0);
                assertNull(CampusPassageSync.decode(show, in));
            }
            in.setByte(0, 0);
            in.writeByte(1);
            in.readerIndex(0);
            assertNull(CampusPassageSync.decode(show, in));
            in.clear();
            CampusJoint.Report r = joint.inspect(p -> 0);
            r.write(in);
            int bytes = in.readableBytes();
            assertTrue(bytes < 1024);
            assertTrue(r.same(joint.read(in)));
            in.readerIndex(0);
            in.setByte(0, Cell.PRIVATE.ordinal());
            assertNull(joint.read(in));
            in.setByte(0, 0);
            in.readerIndex(0);
            in.writerIndex(bytes - 1);
            assertNull(joint.read(in));
        } finally {
            in.release();
        }
    }

    @Test
    public void turnAroundTheSelectedTreadWithoutLosingTheReport() {
        CampusJoint joint = CampusJoint.design(crossing(), true);
        Map<Pos, Cell> base = jointBase(joint);
        Pos selected = new Pos(0, -25, 81, 7);
        for (boolean blocked : new boolean[] { false, true }) {
            if (blocked) base.put(selected, Cell.STEPS_NORTH);
            CampusJoint.Report report = joint.inspect(
                p -> base.getOrDefault(p, Cell.AIR)
                    .ordinal());
            joint.report = report;
            int cursor = -1;
            for (int k = 0; k < joint.checks.size(); k++) if (joint.checks.get(k).pos.equals(selected)) cursor = k;
            assertTrue(
                cursor >= 0 && report.actions()
                    .get(cursor));
            int color = blocked ? JointScene.FAULT : JointScene.PLACEMENT;
            Set<Integer> views = new HashSet<>();
            for (int dir = 0; dir < 4; dir++) {
                JointScene scene = new JointScene(joint, cursor, dir);
                assertTrue(scene.boxes.size() < 1024);
                assertEquals(
                    2,
                    scene.boxes.stream()
                        .filter(box -> box.color == color)
                        .count());
                int[] pixels = new int[GalleryRenderer.W * GalleryRenderer.H];
                new GalleryRenderer(scene).paint(pixels, scene.x, scene.z, dir);
                views.add(java.util.Arrays.hashCode(pixels));
                // The silhouette of the selected stair must survive the view's top and bottom captions.
                int hits = 0;
                for (int y = 54; y < 194; y++) for (int x = 160; x < 232; x++) {
                    int c = pixels[y * GalleryRenderer.W + x];
                    int red = (c >> 16) & 255, green = (c >> 8) & 255;
                    if (blocked ? red - green > 95 : green - red > 105) hits++;
                }
                assertTrue("visible tread " + dir + " " + hits, hits > 80);
                assertTrue(
                    joint.report == report && report.actions()
                        .get(cursor));
            }
            assertEquals(4, views.size());
        }
        base.remove(new Pos(0, -23, 83, 3));
        joint.report = joint.inspect(
            p -> base.getOrDefault(p, Cell.AIR)
                .ordinal());
        int missing = joint.report.faults.nextSetBit(0);
        assertTrue(joint.checks.get(missing).target == null);
        JointScene missingBase = new JointScene(joint, missing, CampusWalk.SOUTH);
        assertTrue(
            missingBase.boxes.stream()
                .filter(box -> box.color == JointScene.FAULT)
                .allMatch(box -> box.x1 - box.x0 < .2 || box.z1 - box.z0 < .2));
    }
}
