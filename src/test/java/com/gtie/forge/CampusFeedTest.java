package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.DOWN;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.UP;
import static net.minecraftforge.common.util.ForgeDirection.WEST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Bill;
import com.gtie.forge.CampusFeed.State;
import com.gtie.forge.CampusProjection.Phase;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusFeedTest {

    private static final CampusPlan INITIAL = CampusPlan.start(new Pos(0, -1, 80, -1));
    private static final Pos GT = pos(76, 81, 88);
    private static final int CODE = MachineFaces.encode(Cell.ACTIVE, NORTH, EAST) + MachineFaces.MV_OFFSET;

    private static Pos pos(int x, int y, int z) {
        return new Pos(0, INITIAL.west + x, y, INITIAL.north + z);
    }

    private static CampusService target(int code) {
        Survey page = Survey.begin(pos(70, 79, 84), pos(77, 83, 89))
            .sample(p -> p.equals(GT) ? code : 0, 240);
        return CampusPassage.select(saved(page), page, SiteReservations.EMPTY, 30, 0, null, 0, false, null);
    }

    private static CampusPlan saved(Survey page) {
        CampusFloors levels = CampusFloors.EMPTY.edit(0, "Shop", 80, 5);
        CampusRooms.Bay bay = CampusRooms.layout(levels, 30)
            .edit(0, CampusRooms.Action.PIN).bay;
        return INITIAL.attach(page, "Mill", levels.patch(30, bay));
    }

    private static CampusFeed glass(Pos at) {
        Survey page = Survey.begin(at, at)
            .sample(p -> GalleryRoute.DRIVE + 3, 1);
        CampusService s = CampusPassage.street(saved(page), page, SiteReservations.EMPTY, 30, 0);
        return CampusFeed.toPort(s, false, 0);
    }

    @Test
    public void oneMachineTwoShaftsAndABlockedBendAcrossZero() {
        CampusService service = target(CODE);
        assertNotNull(service);
        CampusFeed feed = new CampusFeed(service, false);
        assertEquals(pos(57, 79, 85), feed.west.cells.get(0));
        assertEquals(pos(85, 79, 85), feed.east.cells.get(0));
        assertEquals(24, feed.west.cells.size());
        assertEquals(14, feed.east.cells.size());
        assertEquals(pos(76, 80, 88), feed.east.cells.get(13));
        AtomicInteger reads = new AtomicInteger();
        Pos obstacle = pos(82, 79, 85);
        Bill[] both = feed.verify(p -> {
            reads.incrementAndGet();
            if (p.equals(GT)) return CODE ^ 1;
            return p.equals(obstacle) ? Cell.EARTH.ordinal() : 0;
        });
        assertEquals(State.CLEAR, both[0].state);
        assertEquals(State.BLOCKED, both[1].state);
        assertEquals(obstacle, feed.east.cells.get(both[1].index));
        assertEquals(29, reads.get());
        CampusFeed other = new CampusFeed(service, true);
        assertEquals(
            State.CLEAR,
            other.verify(p -> p.equals(GT) ? CODE : p.equals(obstacle) ? Cell.BLOCK.ordinal() : 0)[1].state);
        for (Cell c : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED }) {
            assertEquals(State.GAP, feed.verify(p -> p.equals(GT) ? CODE : c.ordinal())[0].state);
        }
        assertNull(feed.verify(p -> Cell.PRIVATE.ordinal()));
        assertNull(feed.verify(p -> MachineFaces.encode(Cell.IDLE, WEST, EAST) + MachineFaces.MV_OFFSET));
        assertNull(target(CODE - MachineFaces.MV_OFFSET));
    }

    @Test
    public void countOnlyCompatibleCopperDistinguishLooseJointsAndWithholdIncompleteTotals() {
        CampusFeed feed = new CampusFeed(target(CODE), false);
        Pos first = feed.east.cells.get(0), second = feed.east.cells.get(1), last = feed.east.cells.get(13);
        int installed = GalleryCopper.BASE + GalleryCopper.bit(DOWN) + GalleryCopper.bit(WEST);
        Bill intact = feed.east.review(
            p -> p.equals(first) ? installed
                : p.equals(second) ? GalleryCopper.BASE + GalleryCopper.bit(EAST)
                    : p.equals(last) ? GalleryCopper.BASE + GalleryCopper.bit(UP) : 0);
        assertEquals(State.CLEAR, intact.state);
        assertEquals(3, intact.installed);
        assertEquals(0, intact.repairs);
        Bill loose = feed.east
            .review(p -> p.equals(first) || p.equals(second) || p.equals(last) ? GalleryCopper.BASE : 0);
        assertEquals(2, loose.repairs);
        assertEquals(3, loose.installed);
        Bill tee = feed.east.review(
            p -> p.equals(first) ? installed : p.equals(second) ? GalleryCopper.BASE + GalleryCopper.bit(NORTH) : 0);
        assertEquals(State.BRANCH, tee.state);
        assertEquals(0, tee.installed);
        assertEquals(State.BLOCKED, feed.east.review(p -> GalleryRoute.encodeGlass(0)).state);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        loose.write(buf);
        assertEquals(4, buf.readableBytes());
        assertEquals(2, feed.east.read(buf).repairs);
        buf.readerIndex(0);
        buf.setByte(2, 15);
        assertEquals(State.RESCAN, feed.east.read(buf).state);
        buf.release();
        assertTrue(feed.west.cells.size() + feed.east.cells.size() + 1 <= 256);
    }

    @Test
    public void quoteBothBendsAndFindTheClearGlassRouteAcrossZero() {
        CampusFeed feed = glass(GT);
        assertNotNull(feed);
        assertEquals(-1, feed.best());
        assertNull(feed.difference());
        Pos obstacle = pos(82, 79, 85);
        Pos bend = pos(85, 79, 88);
        Pos before = pos(85, 79, 87);
        Pos last = pos(76, 80, 88);
        Bill[] bills = feed.verifyAll(p -> {
            if (p.equals(GT)) return GalleryRoute.DRIVE + 3;
            if (p.equals(obstacle)) return Cell.EARTH.ordinal();
            if (p.equals(before)) return CampusFeed.GLASS + SOUTH.flag;
            if (p.equals(bend)) return CampusFeed.GLASS + NORTH.flag + WEST.flag;
            if (p.equals(last)) return CampusFeed.GLASS + UP.flag;
            return 0;
        });
        assertEquals(State.BLOCKED, bills[1].state);
        assertEquals(obstacle, feed.east.cells.get(bills[1].index));
        assertEquals(State.CLEAR, bills[3].state);
        assertEquals(3, bills[3].installed);
        assertEquals(0, bills[3].repairs);
        PacketBuffer in = new PacketBuffer(Unpooled.buffer());
        for (Bill bill : bills) bill.write(in);
        assertEquals(16, in.readableBytes());
        feed.receive(in);
        assertNull(feed.difference());
        assertEquals(3, feed.best());
        CampusFeed other = feed.turn();
        assertEquals(1, other.best());
        assertEquals(11, other.east.cells.size() - other.bills[1].installed);
        assertEquals(Integer.valueOf(12), other.difference());
        in.readerIndex(0);
        in.setByte(14, 15);
        feed.receive(in);
        assertEquals(-1, feed.best());
        assertNull(feed.difference());
        in.readerIndex(1);
        feed.receive(in);
        assertEquals(State.RESCAN, feed.bills[0].state);
        in.release();
    }

    @Test
    public void northSouthJointSideTapAndUnavailableDriveNeverGiveFalseCredit() {
        CampusFeed feed = glass(GT).turn();
        Pos first = feed.east.cells.get(0), second = feed.east.cells.get(1);
        Bill open = feed.east.review(p -> p.equals(first) || p.equals(second) ? CampusFeed.GLASS : 0);
        assertEquals(2, open.installed);
        assertEquals(1, open.repairs);
        for (int mask = 0; mask < 64; mask++) {
            int cable = CampusFeed.GLASS + mask;
            Bill result = feed.east.review(p -> p.equals(second) ? cable : 0);
            boolean through = (mask & ~(NORTH.flag | SOUTH.flag)) == 0;
            assertEquals(through ? State.CLEAR : State.BRANCH, result.state);
            assertEquals(through ? 1 : 0, result.installed);
        }
        for (Cell unknown : new Cell[] { Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.PRIVATE }) {
            assertNull(feed.verifyAll(p -> unknown.ordinal()));
            Bill gap = feed.west.review(p -> unknown.ordinal());
            assertEquals(State.GAP, gap.state);
            assertEquals(0, gap.installed);
        }
        assertNull(feed.verifyAll(p -> GalleryRoute.DRIVE + 2));
        assertEquals(State.BLOCKED, feed.east.review(p -> GalleryCopper.BASE).state);
    }

    @Test
    public void sharedCellsArePositionsNotPermissionOrASecondBill() {
        CampusFeed feed = new CampusFeed(target(CODE), false);
        assertEquals(5, feed.shared);
        assertNull(feed.common());
        for (int n = 0; n < 5; n++) {
            assertTrue(feed.nextShared());
            assertEquals(feed.east.cells.get(9 + n), feed.common());
            assertEquals(feed.west.cells.get(19 + n), feed.common());
        }
        assertEquals(pos(76, 80, 88), feed.common());
        assertTrue(feed.nextShared());
        assertEquals(pos(76, 79, 85), feed.common());
        feed.bills = feed.verifyAll(p -> p.equals(GT) ? CODE : 0);
        assertEquals(1, feed.best());
        assertEquals(Integer.valueOf(10), feed.difference());
        CampusFeed other = feed.turn();
        assertEquals(2, other.shared);
        assertNull(other.common());
        assertEquals(3, other.best());
        feed.bills = feed.verifyAll(p -> p.equals(GT) ? CODE : Cell.PRIVATE.ordinal());
        assertEquals(-1, feed.best());
        assertNull(feed.difference());
    }

    @Test
    public void reservedColumnIsNotSampledAndAnOpenContactLosesATie() {
        Pos stop = pos(82, 79, 85);
        Survey area = Survey.capture(stop, stop, p -> Cell.AIR);
        PlatformDraft pad = PlatformDraft.local(area, 0, 0, 0, 1, 1);
        SiteReservations sites = SiteReservations.EMPTY.with(pad, false);
        Survey page = Survey.begin(GT, GT)
            .sample(p -> GalleryRoute.DRIVE + 1, 1);
        CampusService s = CampusPassage.street(saved(page), page, sites, 30, 0);
        CampusFeed feed = CampusFeed.toPort(s, false, 0);
        feed.bills = feed.verifyAll(p -> {
            if (p.equals(stop)) throw new AssertionError();
            return p.equals(GT) ? GalleryRoute.DRIVE + 1 : 0;
        });
        assertEquals(State.RESERVED, feed.bills[1].state);
        assertEquals(3, feed.best());
        assertNull(feed.difference());
        CampusFeed mv = new CampusFeed(target(CODE), false);
        Bill open = new Bill(State.CLEAR, -1, 3, 1);
        Bill ready = new Bill(State.CLEAR, -1, 3, 0);
        mv.bills = new Bill[] { ready, open, ready, ready };
        assertEquals(3, mv.best());
        CampusFeed swapped = mv.turn();
        assertEquals(1, swapped.best());
    }

    @Test
    public void receivingBufferAndWaterBathNeedDistinctPipesAndConnectedJoints() {
        for (int code : new int[] { GalleryItems.INLET, MachineFaces.encodeBath(CODE) }) {
            boolean water = code != GalleryItems.INLET;
            int base = water ? CampusFeed.BRONZE : CampusFeed.TIN;
            int wrong = water ? CampusFeed.TIN : CampusFeed.BRONZE;
            Survey page = Survey.begin(GT, GT)
                .sample(p -> code, 1);
            CampusService s = CampusPassage.street(saved(page), page, SiteReservations.EMPTY, 30, 0);
            CampusFeed feed = CampusFeed.toPort(s, true, 0);
            assertNotNull(feed);
            assertTrue(feed.material.pipe());
            assertEquals(water ? 10 : 8, feed.material.flag);
            assertEquals(water ? 1 : 0, s.machines.size());
            Pos first = feed.east.cells.get(0), second = feed.east.cells.get(1);
            Pos last = feed.east.cells.get(13);
            feed.bills = feed.verifyAll(p -> {
                if (p.equals(GT)) return code ^ 1;
                if (p.equals(first)) return base + DOWN.flag + SOUTH.flag;
                if (p.equals(second)) return base + NORTH.flag + SOUTH.flag;
                if (p.equals(last)) return base + UP.flag;
                return 0;
            });
            assertEquals(1, feed.best());
            assertEquals(3, feed.bills[1].installed);
            assertEquals(State.BRANCH, feed.bills[3].state);
            assertEquals(Integer.valueOf(12), feed.difference());
            assertEquals(State.BLOCKED, feed.east.review(p -> wrong).state);
            assertEquals(State.GAP, feed.east.review(p -> Cell.PRIVATE.ordinal()).state);
            assertEquals(State.GAP, feed.east.review(p -> Cell.UNSUPPORTED.ordinal()).state);
            Bill open = feed.east.review(p -> p.equals(first) || p.equals(second) ? base : 0);
            assertEquals(State.DISCONNECTED, open.state);
            assertEquals(1, open.index);
            assertEquals(0, open.installed);
            assertEquals(State.DISCONNECTED, feed.east.review(p -> p.equals(last) ? base : 0).state);
            assertNull(feed.verifyAll(p -> water ? CODE : GalleryItems.DOWN));
            assertNull(feed.verifyAll(p -> Cell.PRIVATE.ordinal()));
            PacketBuffer in = new PacketBuffer(Unpooled.buffer());
            new Bill(State.CLEAR, -1, 1, 1).write(in);
            assertEquals(State.RESCAN, feed.east.read(in).state);
            in.release();
        }
    }

    @Test
    public void shaftRoutesProtectTheSpareAndAllowASecondBayAfterAnObstruction() {
        CampusFeed local = new CampusFeed(target(CODE), false);
        CampusFeed feed = local.link(true);
        assertNotNull(feed);
        assertEquals(pos(94, 81, 89), feed.here());
        assertEquals(35, feed.west.cells.size());
        assertEquals(21, feed.west.spare.size());
        assertEquals(local.east.cells, feed.west.cells.subList(21, 35));
        assertEquals(pos(85, 78, 85), feed.west.cells.get(20));
        Pos obstacle = pos(90, 76, 88);
        java.util.Set<Pos> reads = new java.util.HashSet<>();
        Bill[] results = feed.verifyAll(p -> {
            assertTrue(reads.add(p));
            if (GT.equals(p)) return CODE;
            if (p.equals(obstacle)) return Cell.BLOCK.ordinal();
            if (p.equals(pos(90, 76, 86))) return GalleryCopper.BASE + EAST.flag + WEST.flag;
            return 0;
        });
        assertEquals(State.BLOCKED, results[0].state);
        assertEquals(State.CLEAR, results[1].state);
        assertEquals(1, results[1].installed);
        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
        for (Bill bill : results) bill.write(data);
        assertEquals(8, data.readableBytes());
        feed.receive(data);
        assertEquals(1, feed.best());
        feed.focus(false, true);
        assertEquals(obstacle, feed.here());
        assertNull(feed.difference());
        Pos spare = pos(90, 76, 87);
        feed.bills = feed.verifyAll(p -> p.equals(GT) ? CODE : p.equals(spare) ? GalleryCopper.BASE : 0);
        assertEquals(State.SPARE, feed.bills[0].state);
        feed.focus(false, true);
        assertTrue(feed.spareLane());
        assertEquals(spare, feed.here());
        assertTrue(feed.switchLane());
        assertEquals(pos(94, 81, 89), feed.here());
        for (Cell c : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED }) {
            feed.bills = feed.verifyAll(p -> p.equals(GT) ? CODE : p.equals(spare) ? c.ordinal() : 0);
            assertEquals(State.GAP, feed.bills[0].state);
            assertEquals(0, feed.bills[0].installed);
        }
        feed.bills = feed.verifyAll(p -> p.equals(GT) ? CODE : p.equals(pos(90, 76, 86)) ? GalleryCopper.BASE : 0);
        assertEquals(Integer.valueOf(1), feed.difference());
        assertNull(feed.turn().bills);
        assertNull(feed.local().bills);
        assertNull(feed.verifyAll(p -> Cell.PRIVATE.ordinal()));
        data.readerIndex(0);
        data.setByte(1, 56);
        feed.receive(data);
        assertEquals(-1, feed.best());
        data.release();
    }

    @Test
    public void manualGuideFollowsEveryBendAndChunkSeamUntilThePort() {
        CampusFeed feed = glass(GT).link(true);
        assertTrue(!feed.advance(-1));
        for (Pos corner : new Pos[] { pos(94, 76, 89), pos(94, 76, 88), pos(85, 76, 88), pos(85, 76, 85),
            pos(85, 79, 85), pos(79, 79, 85), pos(76, 79, 85), pos(76, 79, 88), pos(76, 80, 88) }) {
            assertTrue(feed.junction());
            assertEquals(corner, feed.here());
        }
        assertEquals(-1, pos(79, 79, 85).x);
        assertTrue(!feed.junction());
        assertTrue(feed.advance(-1));
        assertEquals(pos(76, 79, 88), feed.here());
        assertTrue(feed.advance(1));
        assertTrue(!feed.advance(1));
        feed.focus(true, false);
        assertEquals(0, feed.step());
        assertTrue(feed.switchLane());
        while (feed.junction()) assertTrue(
            feed.step() < feed.lane()
                .size());
        assertEquals(pos(86, 78, 85), feed.here());
    }

    @Test
    public void savedShaftReopensOnTheSameSideAndBendForEverySupportedPort() {
        for (int code : new int[] { CODE, GalleryRoute.DRIVE + 1, GalleryItems.INLET, MachineFaces.encodeBath(CODE) }) {
            Survey page = Survey.begin(GT, GT)
                .sample(p -> code, 1);
            CampusPlan plan = saved(page);
            CampusService s = CampusPassage.street(plan, page, SiteReservations.EMPTY, 30, 0);
            CampusFeed base = code == CODE ? new CampusFeed(s, false) : CampusFeed.toPort(s, false, 0);
            for (boolean east : new boolean[] { true, false }) for (boolean turn : new boolean[] { true, false }) {
                CampusFeed run = (turn ? base.turn() : base).link(east);
                CampusTrace trace = CampusTrace.of(run, !east);
                assertNotNull(trace);
                CampusFeed again = trace.reopen(CampusPassage.street(plan, page, SiteReservations.EMPTY, 30, 0));
                assertNotNull(again);
                assertEquals(east, again.shaft.east);
                assertEquals(!east, again.focusEast);
                assertEquals(turn, again.zFirst);
                assertEquals(run.material, again.material);
                assertEquals(run.west.cells, again.west.cells);
                assertEquals(run.east.cells, again.east.cells);
                assertNull(again.bills);
            }
        }
    }

    @Test
    public void bothShaftsStayBoundedIncludingWetLevelAndKeepTheirOwnContinuousSpare() {
        for (int code : new int[] { CODE, GalleryRoute.DRIVE + 1, GalleryItems.INLET, MachineFaces.encodeBath(CODE) }) {
            Pos corner = pos(48, 81, 48);
            Survey page = Survey.begin(corner, corner)
                .sample(p -> code, 1);
            CampusService s = CampusPassage.street(saved(page), page, SiteReservations.EMPTY, 30, 0);
            CampusFeed base = code == CODE ? new CampusFeed(s, false) : CampusFeed.toPort(s, false, 0);
            for (boolean east : new boolean[] { true, false }) for (boolean turn : new boolean[] { true, false }) {
                CampusFeed f = (turn ? base.turn() : base).link(east);
                assertEquals(MachineFaces.bath(code) ? 68 : 76, f.shaft.shelf);
                AtomicInteger reads = new AtomicInteger();
                f.bills = f.verifyAll(p -> {
                    reads.incrementAndGet();
                    return p.equals(corner) ? code : 0;
                });
                assertTrue(reads.get() <= 256);
                assertEquals(Integer.valueOf(0), f.difference());
                for (CampusFeed.Branch branch : new CampusFeed.Branch[] { f.west, f.east }) {
                    java.util.Set<Pos> used = new java.util.HashSet<>();
                    for (java.util.List<Pos> lane : java.util.Arrays.asList(branch.cells, branch.spare)) {
                        Pos prev = null;
                        for (Pos p : lane) {
                            assertTrue(used.add(p));
                            if (prev != null) assertEquals(
                                1,
                                Math.abs(p.x - prev.x) + Math.abs(p.y - prev.y) + Math.abs(p.z - prev.z));
                            prev = p;
                        }
                    }
                }
            }
        }
    }

    @Test
    public void missingPiecesBelongToExactlyOnePhaseIncludingWetShaftElbows() {
        for (int code : new int[] { CODE, GalleryRoute.DRIVE + 1, GalleryItems.INLET, MachineFaces.encodeBath(CODE) }) {
            Survey page = Survey.begin(GT, GT)
                .sample(p -> code, 1);
            CampusService s = CampusPassage.street(saved(page), page, SiteReservations.EMPTY, 30, 0);
            CampusFeed base = code == CODE ? new CampusFeed(s, false) : CampusFeed.toPort(s, false, 0);
            for (boolean east : new boolean[] { false, true }) {
                CampusFeed f = base.link(east);
                f.bills = f.verifyAll(p -> p.equals(GT) ? code : 0);
                for (int i = 0; i < 2; i++) {
                    Bill bill = f.bills[i];
                    PacketBuffer buf = new PacketBuffer(Unpooled.wrappedBuffer(bill.pieces));
                    CampusProjection guide = CampusProjection.read(f, i == 1, buf);
                    buf.release();
                    assertNotNull(guide);
                    boolean wet = MachineFaces.bath(code);
                    assertEquals(wet ? 14 : 6, guide.missing(Phase.RISER));
                    assertEquals(wet ? 10 : 2, guide.missing(Phase.HATCH));
                    assertEquals(east ? 14 : 24, guide.missing(Phase.BRANCH));
                    java.util.Set<Pos> used = new java.util.HashSet<>();
                    int total = 0;
                    for (Phase phase = guide.advance(Phase.ALL); phase != Phase.ALL; phase = guide.advance(phase)) {
                        int n = 0;
                        for (int j = 0; j < guide.path.size(); j++) if (guide.gap(j, phase)) {
                            assertTrue(used.add(guide.path.get(j)));
                            n++;
                        }
                        assertEquals(guide.missing(phase), n);
                        total += n;
                    }
                    assertEquals(guide.missing, total);
                    assertEquals(guide.path.size(), total);
                }
            }
        }
    }

    @Test
    public void skipACompletedHatchWithoutBillingItsElbowsTwice() {
        CampusFeed f = glass(GT).link(true);
        int mask = CampusFeed.GLASS + UP.flag + DOWN.flag;
        f.bills = f.verifyAll(
            p -> p.equals(GT) ? GalleryRoute.DRIVE + 3
                : p.equals(pos(85, 77, 85)) || p.equals(pos(85, 78, 85)) ? mask : 0);
        PacketBuffer buf = new PacketBuffer(Unpooled.wrappedBuffer(f.bills[1].pieces));
        CampusProjection guide = CampusProjection.read(f, true, buf);
        buf.release();
        assertEquals(33, guide.missing(Phase.ALL));
        assertEquals(0, guide.missing(Phase.HATCH));
        assertEquals(Phase.BRANCH, guide.advance(Phase.SHELF));
        assertEquals(Phase.ALL, guide.advance(Phase.BRANCH));
    }

    @Test
    public void projectOnlyTheAgreedMasksAndNeverTheSpareLane() {
        CampusFeed run = glass(GT).link(true);
        Pos a = pos(90, 76, 88), b = pos(89, 76, 88);
        int through = CampusFeed.GLASS + WEST.flag + EAST.flag;
        int drive = GalleryRoute.DRIVE + 3;
        run.bills = run.verifyAll(p -> p.equals(GT) ? drive : p.equals(a) ? through : 0);
        Bill before = run.bills[0];
        assertTrue(run.projectable());
        assertTrue(run.switchLane());
        assertTrue(!run.projectable());
        assertTrue(run.switchLane());
        Bill other = run.verifyAll(p -> p.equals(GT) ? drive : p.equals(b) ? through : 0)[0];
        assertEquals(before.installed, other.installed);
        assertNull(CampusProjection.confirm(before, other));
        Bill changed = run.verifyAll(p -> p.equals(GT) ? drive : p.equals(a) ? CampusFeed.GLASS : 0)[0];
        assertNull(CampusProjection.confirm(before, changed));
        Bill blocked = run.verifyAll(p -> p.equals(GT) ? drive : p.equals(a) ? Cell.UNKNOWN.ordinal() : 0)[0];
        assertNull(CampusProjection.confirm(before, blocked));
        byte[] data = CampusProjection
            .confirm(before, run.verifyAll(p -> p.equals(GT) ? drive : p.equals(a) ? through : 0)[0]);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        buf.writeBytes(data);
        CampusProjection guide = CampusProjection.read(run, false, buf);
        assertNotNull(guide);
        assertEquals(35, guide.path.size());
        assertEquals(34, guide.missing);
        assertEquals(21, guide.spare.size());
        assertEquals(GT, guide.input);
        assertEquals(6, guide.missing(Phase.RISER));
        assertEquals(12, guide.missing(Phase.SHELF));
        assertEquals(2, guide.missing(Phase.HATCH));
        assertEquals(14, guide.missing(Phase.BRANCH));
        assertEquals(27, guide.next(27, Phase.BRANCH, i -> true));
        assertEquals(19, guide.next(27, Phase.HATCH, i -> true));
        assertEquals(-1, guide.next(27, Phase.HATCH, i -> i > 20));
        int at = guide.path.indexOf(a);
        assertEquals(EAST.flag + WEST.flag, guide.mask(at));
        assertEquals(at + 1, guide.next(at, Phase.ALL, i -> true));
        assertEquals(-1, guide.next(0, Phase.ALL, i -> i == at));
        assertEquals(0, guide.next(at, Phase.ALL, i -> i == 0));
        buf.readerIndex(1);
        assertNull(CampusProjection.read(run, false, buf));
        for (int mask : new int[] { 0, 65, 255, NORTH.flag + 1 }) {
            buf.readerIndex(0);
            buf.setByte(at, mask);
            assertNull(CampusProjection.read(run, false, buf));
        }
        buf.release();
    }

    @Test
    public void farCornerAndAllFourAlternativesFitOneFinalSlice() {
        Pos corner = pos(95, 81, 48);
        CampusFeed feed = glass(corner);
        AtomicInteger reads = new AtomicInteger();
        Bill[] bills = feed.verifyAll(p -> {
            reads.incrementAndGet();
            return p.equals(corner) ? GalleryRoute.DRIVE + 3 : 0;
        });
        assertEquals(253, reads.get());
        for (Bill b : bills) assertEquals(State.CLEAR, b.state);
    }
}
