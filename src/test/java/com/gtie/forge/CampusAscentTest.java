package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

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
}
