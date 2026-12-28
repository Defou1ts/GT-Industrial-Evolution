package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.Result;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusPassageSync.Request;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusService.Route;
import com.gtie.forge.CampusWalk.Entry;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusPassageTest {

    private static final CampusPlan ORIGIN = CampusPlan.start(new Pos(0, -1, 80, -49));
    private static final Survey DOOR = Survey.capture(pos(49, 80, 123), pos(68, 83, 142), p -> Cell.AIR);
    private static final CampusPlan PLAN = pinned();

    private static Pos pos(int x, int y, int z) {
        return new Pos(0, ORIGIN.west + x, y, ORIGIN.north + z);
    }

    private static CampusPlan pinned() {
        CampusFloors levels = CampusFloors.EMPTY.edit(0, "Shop", 80, 4);
        CampusRooms.Bay bay = CampusRooms.layout(levels, 30)
            .window(0, 1).bay.edit(0, Action.PIN).bay;
        if (!bay.room(0)
            .alongX()) bay = bay.edit(0, Action.REROUTE).bay;
        return ORIGIN.attach(DOOR, "Mill", levels.patch(30, bay));
    }

    private static CampusService select(Entry entry, Survey page, int machine, Pos obstacle) {
        return CampusPassage.select(PLAN, page, SiteReservations.EMPTY, 30, 0, entry, machine, false, obstacle);
    }

    @Test
    public void sameTickCoversBothPatchesAcrossZeroAndStopsAtTheFirstMissingUpperCell() {
        for (Entry e : new Entry[] { Entry.D6, Entry.F6 }) {
            CampusService s = select(e, DOOR, -1, null);
            Route route = s.route;
            assertTrue(route.tentative());
            int before = route.missing;
            List<CampusApproach.Patch> patches = CampusApproach.patches(route, PLAN);
            assertTrue(patches.size() >= 2);
            int seam = patches.get(1).first - 1;
            Part overlap = route.path.get(seam).part;
            Pos stop = pos(overlap.x, 82, overlap.z);
            assertTrue(stop.z < 0 && pos(route.current().x, 82, route.current().z).z > 0);
            AtomicInteger reads = new AtomicInteger();
            Result clear = CampusPassage.inspect(s, p -> {
                reads.incrementAndGet();
                assertTrue(p.y == 81 || p.y == 82);
                return Cell.AIR.ordinal();
            });
            assertEquals(State.CLEAR, clear.state);
            assertEquals(8 + 4 * (route.path.size() - 1), reads.get());
            assertTrue(reads.get() <= 772);
            for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.BLOCK }) {
                Result first = CampusPassage.inspect(s, p -> {
                    assertFalse(p.equals(pos(route.hatch.x, 81, route.hatch.z)));
                    return p.equals(stop) ? cell.ordinal() : Cell.AIR.ordinal();
                });
                assertEquals(cell == Cell.BLOCK ? State.BLOCKED : State.GAP, first.state);
                assertEquals(stop, first.point);
                assertTrue(first.step <= seam);
            }
            Pos hatch = pos(route.hatch.x, 82, route.hatch.z);
            Result later = CampusPassage.inspect(s, p -> p.equals(hatch) ? Cell.BRICK.ordinal() : 0);
            assertEquals(State.BLOCKED, later.state);
            assertEquals(before, route.missing);
            assertTrue(route.tentative());
            assertEquals(0, route.index);
        }
    }

    @Test
    public void rerouteOneHatchWithoutMovingTheOtherOrLosingTheOriginal() {
        CampusLayout layout = new CampusLayout(PLAN, PLAN.floors, DOOR, SiteReservations.EMPTY);
        CampusAvenue avenue = new CampusAvenue(layout);
        CampusService preview = new CampusService(layout, avenue.current());
        preview.choose(Entry.D6);
        Route west = preview.route, east = preview.option(Entry.F6);
        west.jump(20);
        Pos low = pos(68, 82, 102);
        west.inspection = CampusPassage.inspect(preview, p -> p.equals(low) ? Cell.EARTH.ordinal() : 0);
        assertEquals(State.BLOCKED, west.inspection.state);
        assertTrue(preview.detour(Entry.D6));
        assertSame(west, preview.route.direct);
        assertSame(east, preview.option(Entry.F6));
        CampusService server = select(Entry.D6, DOOR, -1, low);
        assertNotNull(server);
        assertEquals(server.route.path.size(), preview.route.path.size());
        for (int i = 0; i < server.route.path.size(); i++) {
            Part part = server.route.path.get(i).part;
            assertFalse(part.meets(68, 102, 1, 1));
            assertEquals(part.x, preview.route.path.get(i).part.x);
            assertEquals(part.z, preview.route.path.get(i).part.z);
        }
        Result bypass = CampusPassage.inspect(server, p -> p.equals(low) ? Cell.EARTH.ordinal() : 0);
        assertEquals(State.CLEAR, bypass.state);
        assertTrue(preview.detour(Entry.D6));
        assertSame(west, preview.route);
        assertEquals(20, west.index);
        west.inspection = new Result(State.BLOCKED, 0, pos(west.hatch.x, 82, west.hatch.z));
        assertFalse(preview.detour(Entry.D6));
        assertTrue(west.noDetour);
        assertSame(west, preview.route);
        west.inspection = new Result(State.GAP, 0, low);
        assertFalse(preview.detour(Entry.D6));
    }

    @Test
    public void aRunningMachineMayIdleButThePanelAndItsLastUpperCellMustStillMatch() {
        Pos gt = pos(66, 81, 87);
        int active = MachineFaces.encode(Cell.ACTIVE, SOUTH, WEST);
        Survey page = Survey.begin(pos(49, 80, 78), pos(80, 87, 95))
            .sample(p -> p.equals(gt) ? active : 0, 8192);
        int idle = MachineFaces.encode(Cell.IDLE, SOUTH, WEST);
        CampusService s = select(Entry.F6, page, 0, null);
        assertNotNull(s);
        assertEquals(State.CLEAR, CampusPassage.inspect(s, p -> p.equals(gt) ? idle : 0).state);
        int rotated = MachineFaces.encode(Cell.ACTIVE, WEST, SOUTH);
        assertSame(CampusPassage.RESCAN, CampusPassage.inspect(s, p -> rotated));
        assertSame(CampusPassage.RESCAN, CampusPassage.inspect(s, p -> Cell.PRIVATE.ordinal()));
        Pos front = pos(66, 82, 88);
        Result hit = CampusPassage.inspect(s, p -> p.equals(gt) ? idle : p.equals(front) ? Cell.GLASS.ordinal() : 0);
        assertEquals(State.BLOCKED, hit.state);
        assertEquals(s.route.path.size() - 1, hit.step);
        assertEquals(front, hit.point);
        assertNull(select(Entry.F6, page, 0, front));
        assertNull(select(Entry.F6, page, -1, null));
        assertNull(select(Entry.F6, page, 1, null));
    }

    @Test
    public void unrelatedPagesUnpinnedRoomsAndUnknownChoicesCannotInitiateAnInspection() {
        Survey other = Survey.capture(pos(1, 80, 1), pos(12, 83, 12), p -> Cell.AIR);
        assertNull(select(Entry.F6, other, -1, null));
        assertNull(select(Entry.E6, DOOR, -1, null));
        assertNull(select(Entry.D6, DOOR, 0, null));
        SiteReservations sites = SiteReservations.EMPTY;
        assertNull(CampusPassage.select(ORIGIN, DOOR, sites, 30, 0, Entry.D6, -1, false, null));
        assertNull(CampusPassage.select(PLAN, DOOR, sites, 31, 0, Entry.D6, -1, false, null));
        assertNull(CampusPassage.select(PLAN, DOOR, sites, 30, 3, Entry.D6, -1, false, null));
        assertNull(CampusPassage.select(PLAN, DOOR, null, 30, 0, Entry.D6, -1, false, null));
    }

    @Test
    public void answerMustBeWithinTheChosenStepAndClearMustReachTheEndpoint() {
        Route r = select(Entry.D6, DOOR, -1, null).route;
        Pos p = pos(r.current().x, 82, r.current().z);
        PacketBuffer in = new PacketBuffer(Unpooled.buffer());
        in.writeByte(State.BLOCKED.ordinal());
        in.writeByte(0);
        in.writeInt(p.x);
        in.writeByte(p.y);
        in.writeInt(p.z);
        assertEquals(p, CampusPassageSync.read(in, r, 0).point);
        in.readerIndex(0);
        in.setByte(6, 80);
        assertSame(CampusPassage.RESCAN, CampusPassageSync.read(in, r, 0));
        in.readerIndex(0);
        in.setByte(6, 82);
        in.setByte(1, r.cover);
        assertSame(CampusPassage.RESCAN, CampusPassageSync.read(in, r, 0));
        in.clear();
        in.writeByte(State.CLEAR.ordinal());
        in.writeByte(0);
        assertSame(CampusPassage.RESCAN, CampusPassageSync.read(in, r, 0));
        in.readerIndex(0);
        in.setByte(1, r.cover);
        assertEquals(State.CLEAR, CampusPassageSync.read(in, r, 0).state);
        in.release();
    }

    private static PacketBuffer request(int id, int machine, int flags, int prior) {
        PacketBuffer in = new PacketBuffer(Unpooled.buffer());
        in.writeLong(123);
        in.writeInt(id);
        in.writeInt(2);
        in.writeByte(30);
        in.writeByte(0);
        in.writeShort(machine);
        in.writeByte(flags);
        in.writeInt(prior);
        return in;
    }

    @Test
    public void ascentNamesOnlyAnUpperFloorAndTravelDirection() {
        int action = CampusPassageSync.ASCENT;
        for (int flags = 0; flags <= 3; flags++) {
            PacketBuffer in = request(2, 1, flags, 0);
            try {
                assertEquals(25, in.readableBytes());
                for (int n = 0; n < 25; n++)
                    assertNull(CampusPassageSync.decode(action, new PacketBuffer(in.slice(0, n))));
                Request stair = CampusPassageSync.decode(action, in);
                assertNotNull(stair);
                assertEquals(1, stair.upper);
                assertFalse(stair.cable());
                in.readerIndex(0);
                assertFalse(stair.matches(CampusPassageSync.decode(in)));
                in.readerIndex(0);
                in.writeByte(0);
                assertNull(CampusPassageSync.decode(action, in));
            } finally {
                in.release();
            }
        }
        for (int[] bad : new int[][] { { 0, 0, 0 }, { 8, 0, 0 }, { -1, 0, 0 }, { 1, 4, 0 }, { 1, 64, 0 },
            { 1, 0, 1 } }) {
            PacketBuffer in = request(2, bad[0], bad[1], bad[2]);
            try {
                assertNull(CampusPassageSync.decode(action, in));
            } finally {
                in.release();
            }
        }
    }

    @Test
    public void onePageCanSelectTheSecondDriveWithoutChangingTheMachineIndex() {
        Survey page = Survey.begin(pos(74, 81, 88), pos(78, 81, 88))
            .sample(p -> {
                if (p.x == ORIGIN.west + 74) return GalleryRoute.DRIVE + 2;
                if (p.x == ORIGIN.west + 75) return GalleryRoute.DRIVE + 1;
                if (p.x == ORIGIN.west + 76) return GalleryRoute.DRIVE + 3;
                return 0;
            }, 5);
        CampusPlan saved = PLAN.attach(page, "Mill");
        PacketBuffer data = request(4, 1, 7, 0);
        Request r = CampusPassageSync.decode(data);
        CampusFeed feed = r.feed(saved, page, SiteReservations.EMPTY);
        assertNotNull(feed);
        assertTrue(feed.service.machines.isEmpty());
        assertEquals(2, feed.service.ports.size());
        assertEquals(1, feed.port);
        assertTrue(feed.zFirst);
        assertEquals(pos(76, 81, 88), feed.service.position(feed.target));
        assertNull(r.feed(PLAN, page, SiteReservations.EMPTY));
        assertNull(r.feed(saved, page, null));
        assertNull(r.feed(saved, DOOR, SiteReservations.EMPTY));
        assertNull(CampusFeed.toPort(feed.service, true, 2));
        assertNull(CampusFeed.toPort(feed.service, true, -1));
        data.release();
    }

    @Test
    public void shaftPacketsCannotChangePortTypeRevisionOrWalkingRequests() {
        Survey page = Survey.begin(pos(76, 81, 88), pos(76, 81, 88))
            .sample(p -> GalleryItems.INLET, 1);
        CampusPlan saved = PLAN.attach(page, "Mill");
        for (int flags = 0; flags < 256; flags++) {
            PacketBuffer data = request(17, 0, flags, 0);
            Request r = CampusPassageSync.decode(data);
            boolean legal = flags <= 11 || flags >= 20 && flags <= 27 || flags >= 36 && flags <= 43;
            assertEquals(legal, r != null);
            if (r != null) {
                CampusFeed feed = r.feed(saved, page, SiteReservations.EMPTY);
                if ((flags & 14) == 8) {
                    assertNotNull(feed);
                    assertEquals(flags >= 16, feed.shaft != null);
                    if (feed.shaft != null) assertEquals(flags >= 32, feed.shaft.east);
                    assertEquals((flags & 1) == 1, feed.zFirst);
                    assertNull(r.feed(PLAN, page, SiteReservations.EMPTY));
                } else assertNull(feed);
            }
            data.release();
        }
    }

    @Test
    public void supplyRequestsAreBoundToTheExactOutputAndBendPair() {
        Pos input = pos(76, 81, 88), source = pos(76, 81, 83), high = pos(76, 84, 83);
        int load = MachineFaces.encode(Cell.ACTIVE, SOUTH, WEST) + MachineFaces.MV_OFFSET;
        Survey page = Survey.begin(source, pos(76, 84, 88))
            .sample(
                p -> p.equals(input) ? load
                    : p.equals(source) ? GalleryRoute.FEED + 2 : p.equals(high) ? GalleryRoute.FEED : 0,
                24);
        CampusPlan saved = PLAN.attach(page, "Mill");
        for (int flags = 0; flags < 256; flags++) {
            PacketBuffer data = request(7, 0, flags, 0);
            data.writeShort(0);
            Request r = CampusPassageSync.decode(data);
            assertEquals(flags == 84 || flags == 85 || flags == 100 || flags == 101, r != null);
            data.release();
        }
        PacketBuffer data = request(7, 0, 100, 0);
        data.writeShort(0);
        Request quote = CampusPassageSync.decode(data);
        CampusFeed view = quote.feed(saved, page, SiteReservations.EMPTY);
        assertEquals(source, view.supply.output);
        quote.quotes = view.verifyAll(p -> p.equals(source) ? GalleryRoute.FEED + 2 : p.equals(input) ? load : 0);
        for (int size = 0; size < 27; size++)
            assertNull(CampusPassageSync.decode(new PacketBuffer(data.slice(0, size))));
        data.release();
        for (int value : new int[] { 0, 1, 2, 3, 4, 4095, 4096, 65535 }) {
            PacketBuffer packet = request(8, 0, 100, 7);
            packet.writeShort(value);
            Request guide = CampusPassageSync.decode(CampusPassageSync.SHOW_A, packet);
            if (value >= 4096) assertNull(guide);
            else {
                CampusFeed selected = guide.feed(saved, page, SiteReservations.EMPTY);
                if (value >= 4) assertNull(selected);
                else {
                    assertEquals(value >= 2 ? high : source, selected.supply.output);
                    assertEquals(value % 2 == 1, selected.swap);
                }
                assertEquals(value == 0, guide.project(quote, quote.quotes) != null);
            }
            packet.release();
        }
    }

    @Test
    public void projectionRequiresThisContainerQuoteAndTheExactSameShaft() {
        Survey page = Survey.begin(pos(76, 81, 88), pos(76, 81, 88))
            .sample(p -> GalleryItems.INLET, 1);
        CampusPlan saved = PLAN.attach(page, "Mill");
        PacketBuffer data = request(12, 0, 40, 0);
        Request paid = CampusPassageSync.decode(data);
        data.release();
        CampusFeed f = paid.feed(saved, page, SiteReservations.EMPTY);
        paid.quotes = f.verifyAll(p -> p.equals(f.service.position(f.target)) ? GalleryItems.INLET : 0);
        for (int id : new int[] { CampusPassageSync.SHOW_A, CampusPassageSync.SHOW_B }) {
            PacketBuffer in = request(13, 0, 40, 12);
            Request choice = CampusPassageSync.decode(id, in);
            assertNotNull(choice.project(paid, paid.quotes));
            assertNull(choice.project(null, paid.quotes));
            assertNull(choice.project(paid, null));
            for (int offset : new int[] { 7, 15, 16, 17, 19, 20, 24 }) {
                in.readerIndex(0);
                int old = in.getUnsignedByte(offset);
                in.setByte(offset, old ^ 1);
                Request spoof = CampusPassageSync.decode(id, in);
                if (spoof != null) assertNull(spoof.project(paid, paid.quotes));
                in.setByte(offset, old);
            }
            in.release();
            for (int invalid : new int[] { 1, 4, 5, 11, 12, 16, 31, 44, 48, 255 }) {
                PacketBuffer bad = request(13, 0, invalid, 12);
                assertNull(CampusPassageSync.decode(id, bad));
                bad.release();
            }
            PacketBuffer first = request(13, 0, 40, 0);
            assertNull(CampusPassageSync.decode(id, first));
            first.release();
        }
    }

    @Test
    public void pipePacketsBindMaterialIndexAndInputRole() {
        Survey page = Survey.begin(pos(74, 81, 88), pos(78, 81, 88))
            .sample(p -> {
                if (p.x == ORIGIN.west + 74) return GalleryItems.DOWN;
                if (p.x == ORIGIN.west + 75) return GalleryItems.INLET;
                if (p.x == ORIGIN.west + 76) return GalleryWater.TANK;
                if (p.x == ORIGIN.west + 77) return 34;
                return 0;
            }, 5);
        CampusPlan saved = PLAN.attach(page, "Mill");
        for (int flags = 6; flags < 12; flags++) for (int index = 0; index < 3; index++) {
            PacketBuffer data = request(17, index, flags, 0);
            Request r = CampusPassageSync.decode(data);
            CampusFeed feed = r.feed(saved, page, SiteReservations.EMPTY);
            if (flags / 2 == 4 + index) {
                assertNotNull(feed);
                assertEquals((flags & 1) != 0, feed.zFirst);
                assertEquals(2, feed.service.ports.size());
                assertEquals(index, feed.port);
            } else assertNull(feed);
            data.release();
        }
    }

    @Test
    public void detourBindsToTheSameRoomRevisionTicketHatchMachineAndFace() {
        PacketBuffer data = request(3, 7, 2, 0);
        Request base = CampusPassageSync.decode(data);
        base.obstruction = pos(68, 82, 102);
        PacketBuffer next = request(4, 7, 2, 3);
        assertEquals(25, next.readableBytes());
        Request detour = CampusPassageSync.decode(next);
        assertSame(base.obstruction, detour.obstacle(base));
        for (int offset : new int[] { 7, 15, 16, 17, 19, 20, 24 }) {
            next.readerIndex(0);
            int b = next.getUnsignedByte(offset);
            next.setByte(offset, b ^ 1);
            Request changed = CampusPassageSync.decode(next);
            assertNull(changed.obstacle(base));
            next.setByte(offset, b);
        }
        for (int n = 0; n < 25; n++) assertNull(CampusPassageSync.decode(new PacketBuffer(next.slice(0, n))));
        next.readerIndex(0);
        next.writeByte(1);
        assertNull(CampusPassageSync.decode(next));
        assertNull(CampusPassageSync.decode(request(4, 7, 2, 4)));
        assertNull(CampusPassageSync.decode(request(4, -1, 2, 0)));
        assertNull(CampusPassageSync.decode(request(4, 1024, 1, 0)));
        assertTrue(
            CampusPassageSync.decode(request(4, 0, 4, 0))
                .cable());
        assertNull(CampusPassageSync.decode(request(4, 0, 5, 2)));
        Request glass = CampusPassageSync.decode(request(4, 0, 6, 0));
        assertTrue(glass.cable() && glass.port());
        assertNull(CampusPassageSync.decode(request(4, -1, 6, 0)));
        assertNull(CampusPassageSync.decode(request(4, 0, 7, 2)));
        assertNull(CampusPassageSync.decode(request(4, 0, 8, 2)));
        assertNull(CampusPassageSync.decode(request(4, -1, 11, 0)));
        assertNull(CampusPassageSync.decode(request(4, 0, 12, 0)));
        data.release();
        next.release();
    }

    @Test
    public void buildingRequiresMatchingRoomAndShaftOnTheSameRevision() {
        Survey page = Survey.begin(pos(76, 81, 88), pos(76, 81, 88))
            .sample(p -> GalleryItems.INLET, 1);
        CampusPlan saved = PLAN.attach(page, "Mill");
        PacketBuffer data = request(12, 0, 40, 0);
        Request quote = CampusPassageSync.decode(CampusPassageSync.FLOOR_A, data);
        data.release();
        CampusFeed run = quote.feed(saved, page, SiteReservations.EMPTY);
        quote.quotes = run.verifyAll(p -> p.equals(run.service.position(run.target)) ? GalleryItems.INLET : 0);
        quote.floor = CampusFloorBill.design(run, false);
        quote.floor.check(SiteReservations.EMPTY, p -> 0);
        PacketBuffer in = request(13, 0, 40, 12);
        Request project = CampusPassageSync.decode(CampusPassageSync.BUILD_A, in);
        assertNull(project.project(quote, quote.quotes));
        project.floor = CampusFloorBill.design(run, false);
        project.floor.check(SiteReservations.EMPTY, p -> 0);
        assertNotNull(project.project(quote, quote.quotes));
        project.floor
            .check(SiteReservations.EMPTY, p -> p.equals(project.floor.points.get(0)) ? Cell.PAVING.ordinal() : 0);
        assertNull(project.project(quote, quote.quotes));
        project.floor = CampusFloorBill.design(run, true);
        assertNull(project.project(quote, quote.quotes));
        in.release();
        for (int id : new int[] { CampusPassageSync.FLOOR_A, CampusPassageSync.BUILD_A, CampusPassageSync.BUILD_B }) {
            PacketBuffer local = request(13, 0, 8, 0);
            assertNull(CampusPassageSync.decode(id, local));
            local.release();
        }
    }

    private static Request section(int id, int part, int prior) {
        PacketBuffer payload = request(prior == 0 ? 12 : 13, 0, 40, prior);
        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
        data.writeByte(part);
        data.writeBytes(payload);
        payload.release();
        Request result = CampusPassageSync.decode(id, data);
        data.release();
        return result;
    }

    @Test
    public void aSectionTicketCannotProjectAnotherBandOrReuseAnOldWindowCount() {
        Survey page = Survey.begin(pos(76, 81, 88), pos(76, 81, 88))
            .sample(p -> GalleryItems.INLET, 1);
        CampusPlan saved = PLAN.attach(page, "Mill");
        for (int invalid : new int[] { 0, CampusFloorBill.LAST + 1, 31, 36, 255 })
            assertNull(section(CampusPassageSync.SECTION_A, invalid, 0));
        Request decks = section(CampusPassageSync.SECTION_A, CampusCrossing.FIRST, 0);
        assertNotNull(decks);
        assertFalse(section(CampusPassageSync.SHOW_SECTION_A, CampusCrossing.FIRST + 1, 12).matches(decks));
        Request quote = section(CampusPassageSync.SECTION_A, CampusFloorBill.WHOLE, 0);
        CampusFeed run = quote.feed(saved, page, SiteReservations.EMPTY);
        quote.quotes = run.verifyAll(p -> p.equals(run.service.position(run.target)) ? GalleryItems.INLET : 0);
        quote.floor = CampusFloorBill.design(run, false, quote.part);
        quote.floor.check(SiteReservations.EMPTY, p -> 0);
        Request show = section(CampusPassageSync.SHOW_SECTION_A, CampusFloorBill.WHOLE, 12);
        assertTrue(show.matches(quote));
        assertFalse(section(CampusPassageSync.SHOW_SECTION_A, CampusFloorBill.ROOF, 12).matches(quote));
        assertNull(section(CampusPassageSync.SHOW_SECTION_A, CampusFloorBill.BASE, 0));
        show.floor = CampusFloorBill.design(run, false, show.part);
        show.floor.check(SiteReservations.EMPTY, p -> 0);
        assertNotNull(show.project(quote, quote.quotes));
        Pos pane = show.floor.points.get(show.floor.targets.indexOf(Cell.GLASS));
        show.floor.check(SiteReservations.EMPTY, p -> p.equals(pane) ? Cell.GLASS.ordinal() : 0);
        assertNull(show.project(quote, quote.quotes));
    }

    private static Request scoped(int part, int zone, int sector, int prior) {
        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
        data.writeByte(part);
        data.writeByte(zone);
        data.writeByte(sector);
        PacketBuffer payload = request(13, 0, 40, prior);
        data.writeBytes(payload);
        payload.release();
        assertEquals(28, data.readableBytes());
        for (int n = 0; n < 28; n++)
            assertNull(CampusPassageSync.decode(CampusPassageSync.SCOPED_A, new PacketBuffer(data.slice(0, n))));
        Request result = CampusPassageSync.decode(CampusPassageSync.SCOPED_A, data);
        data.readerIndex(0);
        data.writeByte(0);
        assertNull(CampusPassageSync.decode(CampusPassageSync.SCOPED_A, data));
        data.release();
        return result;
    }

    @Test
    public void scopedGuideRequiresAnActualGapInTheFreshlyConfirmedStage() {
        int stage = CampusFloorBill.ROOF;
        assertNull(scoped(stage, 0, -2, 12));
        assertNull(scoped(stage, 0, 81, 12));
        assertNull(scoped(stage, 0, 0, 0));
        assertNull(scoped(stage, 1, -1, 12));
        assertNull(scoped(CampusCrossing.FIRST, 4, -1, 12));
        assertNull(scoped(31, 0, -1, 12));
        assertNotNull(scoped(CampusCrossing.FIRST, 3, 77, 12));
        Survey page = Survey.begin(pos(76, 81, 88), pos(76, 81, 88))
            .sample(p -> GalleryItems.INLET, 1);
        CampusPlan saved = PLAN.attach(page, "Mill");
        Request quote = section(CampusPassageSync.SECTION_A, stage, 0);
        CampusFeed run = quote.feed(saved, page, SiteReservations.EMPTY);
        quote.quotes = run.verifyAll(p -> p.equals(run.service.position(run.target)) ? GalleryItems.INLET : 0);
        quote.floor = CampusFloorBill.design(run, false, stage);
        quote.floor.check(SiteReservations.EMPTY, p -> 0);
        for (int sector : new int[] { -1, 0 }) {
            Request show = scoped(stage, 0, sector, 12);
            show.trace = CampusTrace.of(run, false);
            show.floor = CampusFloorBill.design(run, false, stage);
            show.floor.check(SiteReservations.EMPTY, p -> 0);
            assertTrue(show.matches(quote));
            if (sector < 0) {
                assertNotNull(show.project(quote, quote.quotes));
                assertEquals(stage, show.build.part);
                assertEquals(-1, show.build.sector);
            } else {
                assertNull(show.project(quote, quote.quotes));
                assertNull(show.build);
            }
        }
    }

    @Test
    public void independentDoorPairsRequireTheExactAddressPageAndFourthRoom() {
        assertEquals(-1, CampusStorey.combine(32, 32, 1));
        assertEquals(-1, CampusStorey.combine(31, 33, 1));
        assertEquals(-1, CampusStorey.combine(33, 32, 4));
        for (int a = 32; a <= 35; a++) for (int b = 32; b <= 35; b++) {
            if (a == b) continue;
            for (int slot = 0; slot < 4; slot++) {
                int part = CampusStorey.combine(a, b, slot);
                assertFalse(CampusStorey.valid(CampusStorey.code(part, 13)));
                for (int page = 0; page <= 12; page++) {
                    int stage = CampusStorey.code(part, page);
                    assertTrue(CampusStorey.dual(stage));
                    assertEquals(part, CampusStorey.crossing(stage));
                    assertEquals(page, CampusStorey.page(stage));
                    assertEquals(a, CampusStorey.primary(stage));
                    assertEquals(b, CampusStorey.added(stage));
                    assertEquals(slot, CampusStorey.fourth(stage));
                    assertEquals(page == 0, CampusBuild.valid(stage, CampusCrossing.LINK, -1));
                    assertFalse(CampusBuild.valid(stage, 6, 77));
                }
            }
        }
        int stage = CampusStorey.code(CampusStorey.combine(32, 33, 1), 12);
        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
        CampusStorey.writePart(data, stage);
        data.writeByte(CampusCrossing.FOURTH);
        data.writeByte(77);
        PacketBuffer payload = request(13, 0, 40, 12);
        data.writeBytes(payload);
        payload.release();
        assertEquals(30, data.readableBytes());
        for (int n = 0; n < 30; n++)
            assertNull(CampusPassageSync.decode(CampusPassageSync.SCOPED_A, new PacketBuffer(data.slice(0, n))));
        Request show = CampusPassageSync.decode(CampusPassageSync.SCOPED_A, data);
        assertEquals(stage, show.part);
        assertEquals(CampusCrossing.FOURTH, show.zone);
        assertEquals(77, show.sector);
        data.readerIndex(0);
        data.setShort(1, CampusStorey.group(32, 33));
        assertNull(CampusPassageSync.decode(CampusPassageSync.SCOPED_A, data));
        data.release();
    }

    @Test
    public void groupedStageIsCanonicalAndCannotLeakAThirdZoneIntoARegularPair() {
        assertEquals(-1, CampusStorey.group(32, 32));
        assertEquals(-1, CampusStorey.group(31, 33));
        assertEquals(-1, CampusStorey.group(32, 36));
        for (int a = 32; a < 35; a++) for (int b = a + 1; b <= 35; b++) {
            int code = CampusStorey.group(a, b);
            int roof = CampusStorey.code(code, 12);
            assertTrue(roof > 127 && roof < 256);
            assertEquals(a, CampusStorey.primary(roof));
            assertEquals(b, CampusStorey.added(roof));
            assertEquals(code, CampusStorey.crossing(roof));
            assertEquals(roof, scoped(roof, 4, 77, 12).part);
            assertNull(scoped(roof, 2, 77, 12));
            assertNull(scoped(roof, 5, 77, 12));
            assertNull(scoped(CampusStorey.code(a, 1), 4, 77, 12));
            assertNull(scoped(CampusStorey.code(code, 13), 4, 77, 12));
        }
    }
}
