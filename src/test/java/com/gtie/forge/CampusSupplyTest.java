package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.DOWN;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.UP;
import static net.minecraftforge.common.util.ForgeDirection.WEST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Bill;
import com.gtie.forge.CampusFeed.State;
import com.gtie.forge.CampusProjection.Phase;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusSupplyTest {

    private static final CampusPlan ROOT = CampusPlan.start(new Pos(0, -1, 80, -1));
    private static final int LOAD = MachineFaces.encode(Cell.ACTIVE, NORTH, EAST) + MachineFaces.MV_OFFSET;
    private static final int OUT = GalleryRoute.FEED + 2;
    private static final Pos INPUT = pos(76, 81, 88);
    private static final Pos BUFFER = pos(76, 81, 83);

    private static Pos pos(int x, int y, int z) {
        return new Pos(0, ROOT.west + x, y, ROOT.north + z);
    }

    private static CampusFeed route(Pos buffer, int code, int height) {
        return route(buffer, code, height, null, 30);
    }

    private static CampusFeed route(Pos buffer, int code, int height, CampusRooms.Bay opposite, int origin) {
        return route(buffer, code, height, opposite, origin, null, 0);
    }

    private static CampusFeed route(Pos buffer, int code, int height, CampusRooms.Bay opposite, int origin,
        CampusRooms.Bay west, int slot) {
        Survey page = Survey.begin(pos(68, 80, 78), pos(80, 84, 89))
            .sample(p -> p.equals(INPUT) ? LOAD : p.equals(buffer) ? code : 0, 780);
        CampusFloors floors = CampusFloors.EMPTY.edit(0, "Shop", 80, height);
        CampusRooms.Bay bay = CampusRooms.layout(floors, 30)
            .edit(0, CampusRooms.Action.PIN).bay;
        if (opposite != null) {
            floors = floors.patch(31, opposite);
            bay = new CampusRooms.Bay(30, false, new CampusRooms.Room(1, 0, 18, 18, 0, 9));
        }
        CampusPlan plan = ROOT.attach(page, "Mill", floors.patch(30, west == null ? bay : west));
        CampusService s = CampusPassage.select(plan, page, SiteReservations.EMPTY, origin, slot, null, 0, false, null);
        return new CampusFeed(s, false).link(true);
    }

    private static int sample(Pos p) {
        return p.equals(INPUT) ? LOAD : p.equals(BUFFER) ? OUT + 1 : 0;
    }

    @Test
    public void fromBufferToMachineAcrossTheCoreWithOneVerifiedJointAndNoSpareCharge() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        Set<Pos> sampled = new HashSet<>();
        run.bills = run.verifyAll(p -> {
            assertTrue(sampled.add(p));
            return sample(p);
        });
        assertTrue(sampled.size() <= 256);
        assertEquals(0, run.best());
        assertEquals(State.RESERVED, run.bills[1].state);
        assertEquals(124, run.loss());
        assertEquals(62, run.west.cells.size());
        assertEquals(23, run.west.spare.size());
        assertEquals(27, run.west.riserStart);
        assertEquals(pos(76, 82, 83), run.here());
        assertEquals(pos(94, 81, 89), run.west.cells.get(run.west.riserStart));
        Set<Pos> visited = new HashSet<>();
        Pos prev = BUFFER;
        for (Pos p : run.west.cells) {
            assertTrue(visited.add(p));
            assertEquals(1, Math.abs(prev.x - p.x) + Math.abs(prev.y - p.y) + Math.abs(prev.z - p.z));
            prev = p;
        }
        assertEquals(pos(76, 80, 88), prev);
        for (Pos p : run.west.spare) assertTrue(visited.add(p));
        PacketBuffer data = new PacketBuffer(Unpooled.wrappedBuffer(run.bills[0].pieces));
        CampusProjection guide = CampusProjection.read(run, false, data);
        data.release();
        assertNotNull(guide);
        assertEquals(BUFFER, guide.supply.output);
        assertEquals(Phase.SUPPLY, guide.advance(Phase.ALL));
        assertEquals(27, guide.missing(Phase.SUPPLY));
        assertEquals(6, guide.missing(Phase.RISER));
        assertEquals(62, guide.missing);
        Pos obstruction = pos(90, 76, 88);
        CampusFeed swapped = run.connect(0, true);
        swapped.bills = swapped.verifyAll(p -> p.equals(obstruction) ? Cell.BLOCK.ordinal() : sample(p));
        assertEquals(1, swapped.best());
        assertEquals(State.RESERVED, swapped.bills[0].state);
        assertEquals(0, swapped.bills[1].installed);
        assertTrue(swapped.turn().swap);
        assertEquals(BUFFER, swapped.link(false).supply.output);
        assertNull(swapped.local().supply);
    }

    @Test
    public void powerOutputRecheckedBeforePriceAndProjection() {
        CampusFeed trunk = route(BUFFER, OUT, 4);
        CampusFeed run = trunk.connect(0, false);
        assertNull(trunk.connect(1, false));
        assertNull(trunk.connect(-1, true));
        assertNull(
            trunk.local()
                .connect(0, false));
        for (int code : new int[] { GalleryRoute.FEED, Cell.PRIVATE.ordinal(), Cell.UNKNOWN.ordinal(), LOAD, 0 })
            assertNull(run.verifyAll(p -> p.equals(BUFFER) ? code : sample(p)));
        Pos first = run.here();
        for (int mask : new int[] { DOWN.flag | UP.flag, UP.flag, WEST.flag }) {
            Bill result = run.verifyAll(p -> p.equals(first) ? GalleryCopper.BASE + mask : sample(p))[0];
            if (mask == WEST.flag) assertEquals(State.BRANCH, result.state);
            else {
                assertEquals(State.CLEAR, result.state);
                assertEquals(1, result.installed);
                assertEquals(mask == UP.flag ? 1 : 0, result.repairs);
            }
        }
        Pos reserve = pos(95, 83, 89);
        run.bills = run.verifyAll(p -> p.equals(reserve) ? Cell.BLOCK.ordinal() : sample(p));
        assertEquals(State.SPARE, run.bills[0].state);
        run.focus(false, true);
        assertEquals(reserve, run.here());
        assertFalse(run.projectable());
        assertEquals(State.GAP, run.verifyAll(p -> p.equals(reserve) ? Cell.PRIVATE.ordinal() : sample(p))[0].state);
    }

    @Test
    public void allCopperInPlaceCanStillNeedBothEndsAndEverySeamChecked() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        Set<Pos> laid = new HashSet<>(run.west.cells);
        run.bills = run.verifyAll(p -> laid.contains(p) ? GalleryCopper.BASE : sample(p));
        Bill before = run.bills[0];
        assertEquals(62, before.installed);
        assertEquals(63, before.repairs);
        assertTrue(run.projectable());
        Bill after = run.verifyAll(p -> laid.contains(p) ? GalleryCopper.BASE : sample(p))[0];
        PacketBuffer data = new PacketBuffer(Unpooled.wrappedBuffer(CampusProjection.confirm(before, after)));
        CampusProjection guide = CampusProjection.read(run, false, data);
        data.release();
        assertNotNull(guide);
        assertEquals(0, guide.missing);
        assertEquals(BUFFER, guide.endpoint(0, false));
        for (int i = 0; i < 62; i++) {
            assertEquals(guide.path.get(i), guide.endpoint(i, true));
            assertEquals(guide.path.get(i), guide.endpoint(i + 1, false));
            assertEquals(i + 1, guide.nextJoint(i));
        }
        assertEquals(INPUT, guide.endpoint(62, true));
        assertEquals(0, guide.nextJoint(62));
        // Lost permission on either side of the first contact must suppress the guide.
        assertNull(run.verifyAll(p -> p.equals(BUFFER) ? Cell.PRIVATE.ordinal() : sample(p)));
        assertNull(
            CampusProjection
                .confirm(before, run.verifyAll(p -> p.equals(run.here()) ? Cell.PRIVATE.ordinal() : sample(p))[0]));
    }

    @Test
    public void jointBetweenInstalledPiecesIsOneStopAndAirIsNeverARepair() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        Pos first = run.here(), second = run.west.cells.get(1);
        run.bills = run.verifyAll(
            p -> p.equals(first) ? GalleryCopper.BASE + DOWN.flag
                : p.equals(second) ? GalleryCopper.BASE + EAST.flag : sample(p));
        Bill quote = run.bills[0];
        PacketBuffer data = new PacketBuffer(Unpooled.wrappedBuffer(quote.pieces));
        CampusProjection guide = CampusProjection.read(run, false, data);
        data.release();
        assertNotNull(guide);
        assertEquals(60, guide.missing);
        assertEquals(1, guide.repairs);
        assertEquals(first, guide.endpoint(0, false));
        assertEquals(second, guide.endpoint(0, true));
        assertEquals(0, guide.nextJoint(-1));
        assertEquals(-1, guide.nextJoint(0));
        assertEquals(25, guide.missing(Phase.SUPPLY));
    }

    @Test
    public void ceilingOutputUsesOppositeFaceAndLossIncludesExistingCopper() {
        Pos high = pos(76, 84, 83);
        assertNull(route(BUFFER, GalleryRoute.FEED, 4).connect(0, false));
        assertNull(route(high, OUT, 4).connect(0, false));
        assertNull(route(BUFFER, OUT, 3).connect(0, false));
        CampusFeed f = route(high, GalleryRoute.FEED, 4).connect(0, false);
        assertFalse(f.supply.up);
        assertEquals(pos(76, 83, 83), f.here());
        f.bills = f.verifyAll(
            p -> p.equals(high) ? GalleryRoute.FEED
                : p.equals(f.here()) ? GalleryCopper.BASE + UP.flag + EAST.flag : sample(p));
        assertEquals(1, f.bills[0].installed);
        assertEquals(0, f.bills[0].repairs);
        assertEquals(122, f.loss());
        assertTrue(f.projectable());
        CampusFeed longRun = route(pos(74, 81, 83), OUT, 4).connect(0, false);
        assertEquals(128, longRun.loss());
        assertTrue(longRun.exhausted());
        assertNull(longRun.verifyAll(p -> { throw new AssertionError(); }));
        assertFalse(longRun.projectable());
    }

    @Test
    public void reopenByBothFacesAfterReorderingWithoutReusingAPriceOrCrossingARevision() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, true);
        CampusPlan plan = run.service.layout.plan;
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(ROOT.store(owner, plan));
        assertNull(CampusTrace.read(plan, owner));
        CampusTrace trace = CampusTrace.of(run, true);
        assertNotNull(trace);
        assertTrue(trace.remember(plan, owner));
        NBTTagCompound copy = (NBTTagCompound) owner.copy();
        CampusPlan saved = CampusPlan.read(copy, null);
        CampusTrace restored = CampusTrace.read(saved, copy);
        assertEquals("F6 B", restored.name());
        assertNull(CampusTrace.read(saved, new NBTTagCompound()));
        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
        restored.write(data);
        assertEquals(48, data.readableBytes());
        assertNotNull(CampusTrace.decode(saved, CampusTrace.readWords(data)));
        assertNull(CampusTrace.readWords(data));
        data.release();
        assertNull(CampusTrace.decode(saved, new int[11]));
        for (int field : new int[] { 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11 }) {
            int[] broken = restored.encode();
            broken[field] = Integer.MAX_VALUE;
            assertNull(CampusTrace.decode(saved, broken));
        }
        Survey page = Survey.begin(pos(68, 80, 78), pos(80, 84, 89))
            .sample(p -> p.equals(pos(69, 81, 79)) ? LOAD : p.equals(pos(70, 81, 79)) ? OUT : sample(p), 780);
        CampusFeed again = restored.reopen(CampusPassage.street(saved, page, SiteReservations.EMPTY, 30, 0));
        assertNotNull(again);
        assertTrue(again.swap && again.focusEast);
        assertEquals(1, again.sourceIndex);
        assertEquals(run.east.cells, again.east.cells);
        assertNull(again.bills);
        for (int code : new int[] { 0, GalleryRoute.FEED, Cell.UNKNOWN.ordinal(), Cell.PRIVATE.ordinal() }) {
            Survey changed = Survey.begin(pos(68, 80, 78), pos(80, 84, 89))
                .sample(p -> p.equals(BUFFER) ? code : sample(p), 780);
            assertNull(restored.reopen(CampusPassage.street(saved, changed, SiteReservations.EMPTY, 30, 0)));
        }
        CampusPlan updated = saved.attach(page, saved.name);
        assertTrue(saved.store(copy, updated));
        assertNull(CampusTrace.read(updated, copy));
        assertFalse(restored.remember(saved, copy));
        assertNull(restored.reopen(CampusPassage.street(updated, page, SiteReservations.EMPTY, 30, 0)));
    }

    @Test
    public void sectorGuideCountsReentriesWithoutChargingTheSeamTwiceOrTrustingCorruptGaps() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        Pos first = run.here();
        Bill[] pair = run.verifyAll(
            p -> p.equals(first) ? GalleryCopper.BASE + DOWN.flag + UP.flag
                : p.equals(pos(79, 83, 83)) || p.equals(pos(80, 83, 83)) ? GalleryCopper.BASE + WEST.flag + EAST.flag
                    : sample(p));
        assertEquals(3, pair[0].installed);
        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
        for (Bill bill : pair) bill.write(data);
        for (Bill bill : pair) CampusRunSheet.write(data, bill);
        assertEquals(16, data.readableBytes());
        run.receiveShaft(data, true);
        assertEquals(1, run.step());
        assertEquals("E6", CampusPlan.label(run.sector()));
        int start = run.sector(), gaps = run.sectorNeed();
        assertTrue(run.nextSector());
        assertEquals("F6", CampusPlan.label(run.sector()));
        int far = run.sector();
        assertEquals(59, gaps + run.sectorNeed());
        assertTrue(run.nextSector());
        assertEquals(1, run.step());
        int total = 0;
        for (int sector : new int[] { start, far, 0, -2, 81 }) {
            PacketBuffer masks = new PacketBuffer(Unpooled.wrappedBuffer(pair[0].pieces));
            CampusProjection guide = CampusProjection.read(run, false, masks, sector);
            masks.release();
            if (sector != start && sector != far) {
                assertNull(guide);
                continue;
            }
            assertNotNull(guide);
            CampusRunSheet sheet = run.sheet();
            CampusRunSheet.Tally local = sheet.sectors[sector];
            assertEquals(59, sheet.total.needed[0]);
            assertEquals(3, sheet.total.installed[0]);
            assertEquals(24, sheet.total.needed[Phase.SUPPLY.ordinal()]);
            assertEquals(sector == start ? 2 : 1, local.installed[Phase.SUPPLY.ordinal()]);
            for (Phase phase : Phase.values()) assertEquals(local.needed[phase.ordinal()], guide.missing(phase));
            assertEquals(local.needed[0], guide.missing);
            total += guide.missing;
            for (int i = 0; i < guide.path.size(); i++) {
                Pos pos = guide.path.get(i);
                boolean inside = run.service.layout.plan.sector(pos.x, pos.z) == sector;
                assertEquals(inside && pair[0].pieces[i] == 0, guide.gap(i, Phase.ALL));
            }
        }
        assertEquals(59, total);
        for (int n = 0; n < 16; n++) {
            run.receiveShaft(new PacketBuffer(data.slice(0, n)), true);
            assertNull(run.sheet());
            assertEquals(State.RESCAN, run.bills[0].state);
        }
        data.readerIndex(0);
        data.setByte(15, 255);
        run.receiveShaft(data, false);
        assertNull(run.sheet());
        data.readerIndex(0);
        data.setByte(15, 63);
        data.setByte(8, 255);
        run.receiveShaft(data, false);
        assertNull(run.sheet());
        data.release();
    }

    @Test
    public void floorPaysForTheSillAndApproachOnceAndKeepsStoneDistinctAcrossSectors() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill floor = CampusFloorBill.design(run, false);
        assertNotNull(floor);
        assertEquals(CampusFloorBill.Status.CLEAR, floor.status);
        CampusLayout.Part room = run.service.approach.room;
        Set<Pos> visited = new HashSet<>();
        Bill[] pair = run.verifyAll(p -> {
            assertTrue(visited.add(p));
            return p.equals(pos(79, 83, 83)) || p.equals(pos(80, 83, 83)) ? GalleryCopper.BASE + EAST.flag + WEST.flag
                : sample(p);
        });
        Pos kept = floor.points.get(0), placed = floor.points.get(1);
        int lamp = floor.targets.indexOf(Cell.GLOW);
        assertTrue(lamp > 0);
        floor.check(SiteReservations.EMPTY, p -> {
            assertTrue(visited.add(p));
            return p.equals(kept) ? Cell.EARTH.ordinal()
                : p.equals(placed) ? Cell.PAVING.ordinal() : p.equals(floor.points.get(lamp)) ? Cell.GLOW.ordinal() : 0;
        });
        assertTrue(visited.size() <= 1024);
        assertEquals(CampusFloorBill.Status.CLEAR, floor.status);
        assertEquals(floor.points.size(), new HashSet<>(floor.points).size());
        assertEquals(Cell.EARTH, floor.expected(0));
        PacketBuffer wire = new PacketBuffer(Unpooled.buffer());
        floor.write(wire);
        for (Bill b : pair) b.write(wire);
        for (Bill b : pair) CampusRunSheet.write(wire, b);
        assertTrue(wire.readableBytes() <= 265);
        run.receiveFloor(wire, false, CampusFloorBill.FRONT);
        assertTrue(floor.same(run.floorBill()));
        assertFalse(wire.isReadable());
        wire.release();
        CampusFloorBill.Count all = floor.count(run.sheet(), -1);
        assertEquals(1, all.installed[CampusFloorBill.KEEP]);
        assertEquals(1, all.installed[CampusFloorBill.LAMPS]);
        assertEquals(1, all.installed[CampusFloorBill.DECK]);
        assertEquals(2, all.installed[CampusFloorBill.RUN]);
        assertEquals(60, all.needed[CampusFloorBill.RUN]);
        // The entrance overlaps two rows inside the room and adds two outside.
        assertEquals(room.width * room.depth + 4 - 2, all.needed[CampusFloorBill.DECK]);
        int installed = 0, missing = 0;
        for (int sector : floor.sectors(run.sheet())) if (sector != -1) {
            CampusFloorBill.Count c = floor.count(run.sheet(), sector);
            installed += c.installed[CampusFloorBill.TOTAL];
            missing += c.needed[CampusFloorBill.TOTAL];
        }
        assertEquals(5, installed);
        assertEquals(all.needed[CampusFloorBill.TOTAL], missing);
        assertEquals(
            floor.points.size() - java.util.Collections.frequency(floor.targets, Cell.AIR) + 62,
            installed + missing);
        run.focus(true, true);
        assertNull(run.floorBill());
    }

    @Test
    public void unknownFloorOccupiedDoorAndConflictingConduitWithholdTheWholeRoom() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill floor = CampusFloorBill.design(run, false);
        Pos door = floor.points.get(floor.targets.indexOf(Cell.AIR));
        for (Cell cell : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED, Cell.ACTIVE, Cell.CABLE }) {
            CampusFloorBill closed = CampusFloorBill.design(run, false);
            closed.check(SiteReservations.EMPTY, p -> p.equals(door) ? cell.ordinal() : 0);
            assertEquals(CampusFloorBill.Status.UNKNOWN, closed.status);
            assertNull(closed.conflict);
            assertFalse(closed.same(floor));
        }
        floor.check(SiteReservations.EMPTY, p -> p.equals(door) ? Cell.EARTH.ordinal() : 0);
        assertEquals(CampusFloorBill.Status.CLASH, floor.status);
        assertEquals(door, floor.conflict);
        run.west.cells.add(floor.points.get(0));
        assertEquals(CampusFloorBill.Status.CLASH, CampusFloorBill.design(run, false).status);
    }

    @Test
    public void floorDecoderRejectsTruncationReservedCodesAndBogusCreditForOpenDoor() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill floor = CampusFloorBill.design(run, false);
        floor.check(SiteReservations.EMPTY, p -> 0);
        PacketBuffer wire = new PacketBuffer(Unpooled.buffer());
        floor.write(wire);
        for (int i = 0; i < wire.readableBytes(); i++)
            assertNull(CampusFloorBill.read(run, false, CampusFloorBill.FRONT, new PacketBuffer(wire.slice(0, i))));
        for (int i : new int[] { 0, floor.targets.indexOf(Cell.AIR), floor.targets.indexOf(Cell.GLASS) }) {
            int offset = 1 + i / 4;
            int credit = i == 0 ? 3 : floor.targets.get(i) == Cell.AIR ? 1 : 2;
            wire.setByte(offset, credit << (2 * (i % 4)));
            wire.readerIndex(0);
            assertNull(CampusFloorBill.read(run, false, CampusFloorBill.FRONT, wire));
            wire.setByte(offset, 0);
        }
        wire.release();
    }

    @Test
    public void localCourseAdvancesOnlyOnMatchingVisibleBlocksWithoutChangingTheBill() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill floor = CampusFloorBill.design(run, false);
        floor.check(SiteReservations.EMPTY, p -> 0);
        CampusFloorBill snapshot = CampusFloorBill.design(run, false);
        snapshot.check(SiteReservations.EMPTY, p -> 0);
        CampusCourse guide = new CampusCourse(floor, -1);
        java.util.BitSet placed = new java.util.BitSet();
        java.util.function.IntFunction<Cell> live = i -> placed.get(i) ? floor.targets.get(i) : Cell.AIR;
        assertTrue(guide.refresh(live, i -> true, false));
        int row = guide.y, initial = guide.remaining, first = guide.first;
        assertTrue(guide.visible.cardinality() <= 128);
        assertEquals(guide.next, first);
        placed.set(first);
        assertTrue(guide.refresh(live, i -> true, false));
        assertFalse(guide.visible.get(first));
        assertEquals(initial - 1, guide.remaining);
        assertEquals(row, guide.y);
        while (guide.first >= 0 && guide.y == row) {
            placed.or(guide.visible);
            assertTrue(guide.refresh(live, i -> true, false));
        }
        assertEquals(row + 1, guide.y);
        assertTrue(guide.refresh(live, i -> true, true));
        assertEquals(row + 2, guide.y);
        while (guide.first >= 0) {
            placed.or(guide.visible);
            assertTrue(guide.refresh(live, i -> true, false));
        }
        assertEquals(0, guide.remaining);
        assertTrue(guide.visible.isEmpty());
        assertTrue(floor.same(snapshot));
        placed.clear(first);
        assertFalse(guide.refresh(live, i -> true, false));
    }

    @Test
    public void localWorkCannotHideChangesToUnshownRowsOrWrongMaterialOrOldCredit() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill floor = CampusFloorBill.design(run, false);
        floor.check(SiteReservations.EMPTY, p -> p.equals(floor.points.get(0)) ? Cell.EARTH.ordinal() : 0);
        for (int variant = 0; variant < 6; variant++) {
            int mode = variant;
            CampusCourse guide = new CampusCourse(floor, -1);
            assertTrue(guide.refresh(floor::expected, i -> i != 1, false));
            int target = variant == 0 ? 1
                : variant == 1 ? floor.targets.indexOf(Cell.GLASS) : variant == 2 ? 0 : guide.first;
            assertFalse(
                guide.refresh(
                    i -> i != target ? floor.expected(i)
                        : mode == 2 ? Cell.AIR
                            : mode == 3 ? Cell.BRICK : mode == 4 ? Cell.UNKNOWN : floor.targets.get(i),
                    i -> mode != 5,
                    false));
        }
    }

    @Test
    public void pointAtAnyVisibleGapAndReadItsRemainingMaterialInThisRow() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill floor = CampusFloorBill.design(run, false);
        floor.check(SiteReservations.EMPTY, p -> 0);
        CampusCourse guide = new CampusCourse(floor, -1);
        int window = floor.targets.indexOf(Cell.GLASS);
        Pos pane = floor.points.get(window);
        assertTrue(guide.refresh(floor::expected, i -> true, false));
        assertEquals(-1, guide.at(pane.x, pane.y, pane.z));
        for (int y = floor.floor; y < pane.y; y++) assertTrue(guide.refresh(floor::expected, i -> true, true));
        int panes = guide.needed(Cell.GLASS);
        assertTrue(panes > 0 && panes < guide.remaining);
        assertEquals(window, guide.at(pane.x, pane.y, pane.z));
        assertEquals(-1, guide.at(pane.x, pane.y + 1, pane.z));
        assertTrue(guide.refresh(floor::expected, i -> i != window, false));
        assertEquals(-1, guide.at(pane.x, pane.y, pane.z));
        assertEquals(panes, guide.needed(Cell.GLASS));
        assertTrue(guide.refresh(floor::expected, i -> true, false));
        assertTrue(guide.refresh(i -> i == window ? Cell.GLASS : floor.expected(i), i -> true, false));
        assertEquals(panes - 1, guide.needed(Cell.GLASS));
        assertEquals(-1, guide.at(pane.x, pane.y, pane.z));
        assertTrue(floor.missing(window, -1));
    }

    private static CampusFloorBill checkedSection(CampusFeed run, int part) {
        CampusFloorBill bill = CampusFloorBill.design(run, false, part);
        assertNotNull(bill);
        assertEquals(CampusFloorBill.Status.CLEAR, bill.status);
        Set<Pos> samples = new HashSet<>();
        Bill[] pair = run.verifyAll(p -> {
            samples.add(p);
            return sample(p);
        });
        assertTrue(samples.size() <= run.shaftSamples());
        bill.check(SiteReservations.EMPTY, p -> {
            assertTrue(samples.add(p));
            return p.y == bill.floor ? Cell.EARTH.ordinal() : 0;
        });
        assertTrue(samples.size() <= 1024);
        PacketBuffer wire = new PacketBuffer(Unpooled.buffer());
        bill.write(wire);
        for (Bill line : pair) line.write(wire);
        for (Bill line : pair) CampusRunSheet.write(wire, line);
        assertTrue(wire.readableBytes() <= 329);
        run.receiveFloor(wire, false, part);
        assertTrue(bill.same(run.floorBill()));
        assertFalse(wire.isReadable());
        wire.release();
        return bill;
    }

    private static CampusFeed pair(int door, int origin) {
        return pair(door, origin, 4);
    }

    private static CampusFeed pair(int door, int origin, int height) {
        CampusRooms.Bay other = new CampusRooms.Bay(
            31,
            false,
            new CampusRooms.Room(0, 0, 8, 18, 0, door),
            new CampusRooms.Room(10, 0, 8, 18, 0, 0));
        return route(BUFFER, OUT, height, other, origin).connect(0, false);
    }

    @Test
    public void bothDecksShareTheSameTwoWidePassageAndOneRun() {
        CampusFeed run = pair(9, 30);
        int part = CampusCrossing.FIRST;
        assertEquals(part, CampusCrossing.next(run, -1));
        assertNull(CampusFloorBill.design(run, false, part + 1));
        assertNull(CampusFloorBill.design(pair(0, 30), false, part));
        assertNull(CampusFloorBill.design(pair(24, 30), false, part));
        CampusFloorBill bill = checkedSection(run, part);
        assertEquals(532, bill.points.size());
        assertEquals(48, java.util.Collections.frequency(bill.targets, Cell.AIR));
        CampusFloorBill.Count all = bill.count(run.sheet(), -1);
        assertEquals(484, all.installed[CampusFloorBill.KEEP]);
        assertEquals(62, all.needed[CampusFloorBill.RUN]);
        int[] expect = { 484, 324, 16, 144 };
        for (int zone = 0; zone <= 3; zone++) {
            int subtotal = 0;
            for (int id : bill.sectors(run.sheet(), zone)) {
                if (id == -1) continue;
                CampusFloorBill.Count row = bill.count(run.sheet(), id, zone);
                if (zone != 0) assertEquals(0, row.needed[CampusFloorBill.RUN]);
                subtotal += row.installed[CampusFloorBill.KEEP];
            }
            assertEquals(expect[zone], subtotal);
            if (zone != 0) assertEquals(expect[zone], all.present[zone]);
        }
        assertNull(bill.count(run.sheet(), -1, 4));
        CampusFloorBill reverse = CampusFloorBill.design(pair(9, 31), false, part);
        assertEquals(bill.points, reverse.points);
        assertEquals(bill.targets, reverse.targets);
        CampusFloorBill bend = checkedSection(pair(14, 30), part);
        assertEquals(26, bend.count(run.sheet(), -1, CampusCrossing.LINK).installed[CampusFloorBill.KEEP]);
        for (int x = 71; x <= 72; x++) for (int z = 132; z <= 138; z++) for (int y = 80; y <= 82; y++)
            assertEquals(y == 80 ? Cell.PAVING : Cell.AIR, bend.targets.get(bend.points.indexOf(pos(x, y, z))));
    }

    @Test
    public void nextOpenDeckSkipsExistingWorkAndCableSectorsEvenAcrossNegativeCoordinates() {
        CampusFeed run = pair(9, 30);
        CampusFloorBill bill = checkedSection(run, CampusCrossing.FIRST);
        assertNull(bill.count(run.sheet(), -1).nextGap);
        Pos a = pos(76, 80, 124), b = pos(83, 80, 141);
        int first = bill.plan.sector(a.x, a.z), last = bill.plan.sector(b.x, b.z);
        bill.check(SiteReservations.EMPTY, p -> p.y != 80 || p.equals(a) || p.equals(b) ? 0 : Cell.EARTH.ordinal());
        assertTrue(a.x < 0 && b.x >= 0);
        assertEquals(a, bill.count(run.sheet(), -1).nextGap);
        assertNull(bill.count(run.sheet(), -1, CampusCrossing.LINK).nextGap);
        CampusFloorBill.Count section = bill.count(run.sheet(), first, CampusCrossing.EAST);
        assertEquals(last, section.nextSector);
        assertEquals(b, section.nextGap);
        assertEquals(a.x, section.minX);
        assertEquals(-1, section.maxX);
        assertEquals(a.z, section.minZ);
        assertEquals(a.z + 3, section.maxZ);
        assertEquals(a, bill.count(run.sheet(), last).nextGap);
        bill.check(SiteReservations.EMPTY, p -> p.y != 80 || p.equals(b) ? 0 : Cell.PAVING.ordinal());
        assertEquals(b, bill.count(run.sheet(), -1).nextGap);
        assertNull(bill.count(run.sheet(), last).nextGap);
    }

    @Test
    public void zoneFilterDoesNotRelaxTheOtherRoomOrCreditUnshownWork() {
        CampusFeed run = pair(9, 30);
        int part = CampusCrossing.FIRST;
        CampusFloorBill bill = checkedSection(run, part);
        bill.check(SiteReservations.EMPTY, p -> 0);
        CampusCourse guide = new CampusCourse(bill, -1, CampusCrossing.LINK);
        assertTrue(guide.refresh(bill::expected, i -> true, false));
        assertEquals(16, guide.remaining);
        assertEquals(16, guide.visible.cardinality());
        Pos first = pos(71, 80, 132), second = pos(72, 80, 132);
        int index = bill.points.indexOf(first);
        assertTrue(guide.visible.get(index));
        assertTrue(guide.visible.get(bill.points.indexOf(second)));
        assertTrue(guide.refresh(i -> i == index ? Cell.PAVING : bill.expected(i), i -> true, false));
        assertEquals(15, guide.remaining);
        Pos far = pos(83, 80, 141);
        int other = bill.points.indexOf(far);
        assertTrue(other >= 0);
        assertFalse(guide.refresh(i -> i == index || i == other ? Cell.PAVING : bill.expected(i), i -> true, false));
        CampusFloorBill updated = CampusFloorBill.design(run, false, part);
        updated.check(SiteReservations.EMPTY, p -> p.equals(first) ? Cell.PAVING.ordinal() : 0);
        assertFalse(bill.same(updated));
        assertEquals(15, updated.count(run.sheet(), -1, CampusCrossing.LINK).pending[CampusCrossing.LINK]);
        for (Pos target : new Pos[] { far, pos(76, 82, 133), pos(68, 81, 132) }) {
            for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE, Cell.UNSUPPORTED }) {
                CampusFloorBill denied = CampusFloorBill.design(run, false, part);
                denied.check(SiteReservations.EMPTY, p -> p.equals(target) ? cell.ordinal() : 0);
                assertEquals(CampusFloorBill.Status.UNKNOWN, denied.status);
                assertNull(denied.count(run.sheet(), -1));
                assertNull(denied.conflict);
            }
            CampusFloorBill blocked = CampusFloorBill.design(run, false, part);
            blocked.check(SiteReservations.EMPTY, p -> p.equals(target) ? Cell.BRICK.ordinal() : 0);
            assertEquals(target, blocked.conflict);
            assertFalse(bill.same(blocked));
        }
        SiteReservations sites = SiteReservations.EMPTY.with(
            PlatformDraft.local(
                Survey.begin(far, far)
                    .sample(p -> 0, 1),
                0,
                0,
                0,
                1,
                1),
            false);
        CampusFloorBill reserved = CampusFloorBill.design(run, false, part);
        reserved.check(sites, p -> {
            assertFalse(p.equals(far));
            return 0;
        });
        assertEquals(CampusFloorBill.Status.UNKNOWN, reserved.status);
        assertNull(reserved.count(run.sheet(), -1, CampusCrossing.WEST));
    }

    @Test
    public void allRoomSectionsPartitionTheSameBillAndMatchTheSavedShell() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill all = checkedSection(run, CampusFloorBill.WHOLE);
        CampusFloorBill.Count total = all.count(run.sheet(), -1);
        CampusLayout.Part room = run.service.approach.room;
        CampusFacade shell = CampusFacade.select(
            all.plan,
            run.service.layout.page,
            new CampusFacade.Choice(30, 0, 0, CampusFacade.finish(room.bay, 0), CampusFacade.Section.ROOM));
        java.util.Map<Pos, Cell> geometry = new java.util.HashMap<>();
        for (CampusFlight.Point point : shell.points) assertNull(geometry.put(point.pos, point.target));
        for (int i = 0; i < all.points.size(); i++) {
            Pos p = all.points.get(i);
            if (p.y > all.floor && all.targets.get(i) != Cell.AIR) assertEquals(all.targets.get(i), geometry.remove(p));
        }
        assertTrue(geometry.isEmpty());
        assertEquals(62 + shell.points.size(), total.needed[CampusFloorBill.TOTAL]);
        assertEquals(room.width * room.depth + 4, total.installed[CampusFloorBill.TOTAL]);
        int[] required = new int[total.needed.length], here = new int[total.needed.length];
        Set<Pos> sections = new HashSet<>();
        for (int part = CampusFloorBill.BASE; part <= CampusFloorBill.WALLS; part++) {
            CampusFloorBill bill = checkedSection(run, part);
            assertFalse(bill.same(all));
            for (int i = 0; i < bill.points.size(); i++)
                if (bill.targets.get(i) != Cell.AIR) assertTrue(sections.add(bill.points.get(i)));
            if (part == CampusFloorBill.ROOF) assertEquals(
                (room.width - 2) * (room.depth - 2),
                bill.count(run.sheet(), -1).needed[CampusFloorBill.TOTAL]);
            for (int sector : bill.sectors(run.sheet())) if (sector >= 0) {
                CampusFloorBill.Count slice = bill.count(run.sheet(), sector);
                for (int i = 0; i < required.length; i++) {
                    required[i] += slice.needed[i];
                    here[i] += slice.installed[i];
                }
            }
        }
        org.junit.Assert.assertArrayEquals(total.needed, required);
        org.junit.Assert.assertArrayEquals(total.installed, here);
        assertEquals(shell.points.size() + room.width * room.depth + 4, sections.size());
    }

    @Test
    public void tallRoomRequiresBoundedBandsWithNoPartialTotalAndOneTopEdge() {
        CampusFeed run = route(BUFFER, OUT, 32).connect(0, false);
        CampusFloorBill all = CampusFloorBill.design(run, false, CampusFloorBill.WHOLE);
        assertEquals(CampusFloorBill.Status.LARGE, all.status);
        assertTrue(all.points.size() + run.shaftSamples() <= 1024);
        all.check(SiteReservations.EMPTY, p -> { throw new AssertionError(); });
        assertNull(all.count(run.sheet(), -1));
        CampusLayout.Part room = run.service.approach.room;
        assertEquals(11, all.bands);
        Set<Pos> top = new HashSet<>();
        for (int part = CampusFloorBill.BASE; part < CampusFloorBill.WALLS + all.bands; part++) {
            CampusFloorBill bill = checkedSection(run, part);
            if (part >= CampusFloorBill.WALLS) {
                assertEquals(all.floor + 1 + (part - CampusFloorBill.WALLS) * 3, bill.low);
                assertTrue(bill.high >= bill.low && bill.high - bill.low < 3);
            }
            for (Pos pos : bill.points) if (pos.y == all.high) assertTrue(top.add(pos));
        }
        assertEquals(room.width * room.depth, top.size());
        assertNull(CampusFloorBill.design(run, false, CampusFloorBill.WALLS + all.bands));
        assertNull(CampusFloorBill.design(run, false, -1));
    }

    @Test
    public void hiddenRoofAndWindowChangesInvalidCreditAndProtectedSitesAbortTheQuote() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill before = checkedSection(run, CampusFloorBill.WHOLE);
        CampusFloorBill cap = checkedSection(run, CampusFloorBill.ROOF);
        Pos skylight = cap.points.get(cap.targets.indexOf(Cell.GLASS));
        CampusFloorBill walls = checkedSection(run, CampusFloorBill.WALLS);
        Pos window = walls.points.get(walls.targets.indexOf(Cell.GLASS));
        for (Pos target : new Pos[] { skylight, window }) {
            CampusFloorBill other = CampusFloorBill.design(run, false, CampusFloorBill.WHOLE);
            other.check(
                SiteReservations.EMPTY,
                p -> p.equals(target) ? Cell.GLASS.ordinal() : p.y == other.floor ? Cell.EARTH.ordinal() : 0);
            assertEquals(CampusFloorBill.Status.CLEAR, other.status);
            assertFalse(before.same(other));
            assertEquals(
                before.count(run.sheet(), -1).needed[CampusFloorBill.GLASS] - 1,
                other.count(run.sheet(), -1).needed[CampusFloorBill.GLASS]);
            for (Cell denied : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED }) {
                CampusFloorBill hidden = CampusFloorBill.design(run, false, CampusFloorBill.WHOLE);
                hidden.check(SiteReservations.EMPTY, p -> p.equals(target) ? denied.ordinal() : 0);
                assertEquals(CampusFloorBill.Status.UNKNOWN, hidden.status);
                assertNull(hidden.count(run.sheet(), -1));
                assertNull(hidden.conflict);
            }
        }
    }

    @Test
    public void roomMapPartitionsOnlyMaterialsAndPicksTheRightSectorAcrossEveryCourse() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        for (int part : new int[] { CampusFloorBill.FRONT, CampusFloorBill.WHOLE, CampusFloorBill.BASE,
            CampusFloorBill.WALLS, CampusFloorBill.ROOF }) {
            CampusFloorBill bill = checkedSection(run, part);
            CampusRoomMap map = new CampusRoomMap(bill, -1);
            assertEquals(part == CampusFloorBill.BASE ? bill.floor : Math.max(bill.low, bill.floor + 1), map.y);
            assertFalse(map.show(bill.low - 1));
            assertFalse(map.show(bill.high + 1));
            assertEquals(-1, map.pick(map.left - .1, map.top));
            assertEquals(-1, map.pick(map.left, map.top - .1));
            assertEquals(-1, map.pick(Double.NaN, map.top));
            for (int sector : bill.sectors(run.sheet(), CampusCrossing.ALL)) {
                map.select(sector);
                for (int y = bill.low; y <= bill.high; y++) {
                    assertTrue(map.show(y));
                    int present = 0, gap = 0;
                    for (int i = 0; i < bill.points.size(); i++) {
                        Pos p = bill.points.get(i);
                        if (p.y != y) continue;
                        int hit = map.pick(map.left + 4 * (p.x - map.west) + 2, map.top + 4 * (p.z - map.north) + 2);
                        if (bill.targets.get(i) == Cell.AIR) {
                            assertEquals(-1, hit);
                            continue;
                        }
                        assertEquals(i, hit);
                        if (sector != -1 && bill.plan.sector(p.x, p.z) != sector) continue;
                        if (bill.done(i)) present++;
                        else gap++;
                    }
                    assertEquals(gap, map.needed);
                    assertEquals(present, map.done);
                    CampusCourse guide = new CampusCourse(bill, sector);
                    assertEquals(gap > 0, guide.startAt(y));
                    if (gap != 0) {
                        assertTrue(guide.refresh(bill::expected, i -> true, false));
                        assertEquals(y, guide.y);
                        assertEquals(gap, guide.remaining);
                    }
                }
            }
        }
    }

    @Test
    public void selectedSkylightStillChecksHiddenDoorwayAndCyclesBackToUnfinishedWall() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill bill = checkedSection(run, CampusFloorBill.WHOLE);
        CampusRoomMap map = new CampusRoomMap(bill, -1);
        assertTrue(map.show(bill.high));
        int wall = bill.floor + 1;
        assertEquals(wall, map.next);
        int door = bill.targets.indexOf(Cell.AIR);
        assertTrue(door >= 0);
        CampusCourse guide = new CampusCourse(bill, -1);
        assertFalse(guide.startAt(bill.floor));
        assertFalse(guide.startAt(bill.high + 1));
        assertTrue(guide.startAt(map.y));
        assertFalse(guide.refresh(i -> i == door ? Cell.PAVING : bill.expected(i), i -> true, false));
        assertTrue(guide.refresh(bill::expected, i -> true, false));
        assertTrue(guide.needed(Cell.GLASS) > 0);
        assertTrue(guide.refresh(bill::expected, i -> true, true));
        assertEquals(wall, guide.y);
    }

    @Test
    public void isolateGlassWithoutHidingChangesToTheRibsOrCreditingHiddenGlass() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill cap = checkedSection(run, CampusFloorBill.ROOF);
        CampusCourse guide = new CampusCourse(cap, -1);
        assertTrue(guide.refresh(cap::expected, i -> true, false));
        int glass = guide.visible.stream()
            .filter(i -> cap.targets.get(i) == Cell.GLASS)
            .findFirst()
            .getAsInt();
        int rib = guide.visible.stream()
            .filter(i -> cap.targets.get(i) != Cell.GLASS)
            .findFirst()
            .getAsInt();
        int total = guide.remaining;
        guide.isolate(glass);
        assertTrue(guide.refresh(cap::expected, i -> true, false));
        assertEquals(Cell.GLASS, guide.focus);
        assertEquals(total, guide.remaining);
        assertTrue(
            guide.visible.stream()
                .allMatch(i -> cap.targets.get(i) == Cell.GLASS));
        assertFalse(guide.visible.get(rib));
        assertFalse(guide.refresh(i -> i == rib ? cap.targets.get(i) : cap.expected(i), i -> true, false));
        guide.isolate(-1);
        assertTrue(guide.refresh(cap::expected, i -> true, false));
        assertTrue(guide.visible.get(rib));
        guide.isolate(glass);
        assertTrue(guide.refresh(cap::expected, i -> true, false));
        java.util.BitSet built = new java.util.BitSet();
        while (guide.focus != null) {
            assertFalse(guide.visible.isEmpty());
            built.or(guide.visible);
            assertTrue(guide.refresh(i -> built.get(i) ? cap.targets.get(i) : cap.expected(i), i -> true, false));
        }
        assertEquals(total - built.cardinality(), guide.remaining);
        assertEquals(0, guide.needed(Cell.GLASS));
        assertTrue(guide.visible.get(rib));
    }

    @Test
    public void aWideSkylightCanBePagedWithoutIgnoringTheFirstHalf() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusFloorBill cap = checkedSection(run, CampusFloorBill.ROOF);
        CampusCourse guide = new CampusCourse(cap, -1);
        assertTrue(guide.refresh(cap::expected, i -> true, false));
        assertTrue(guide.pages > 1);
        int hidden = guide.next;
        java.util.BitSet shown = (java.util.BitSet) guide.visible.clone();
        assertEquals(128, shown.cardinality());
        int count = guide.remaining;
        for (int i = 1; i < guide.pages; i++) {
            assertTrue(guide.refresh(cap::expected, j -> true, false, true));
            assertEquals(i, guide.page);
            assertFalse(shown.intersects(guide.visible));
            shown.or(guide.visible);
            assertTrue(guide.visible.cardinality() <= 128);
            assertEquals(count, guide.remaining);
        }
        assertEquals(count, shown.cardinality());
        assertFalse(guide.refresh(i -> i == hidden ? cap.targets.get(i) : cap.expected(i), j -> true, false));
        assertTrue(guide.refresh(cap::expected, j -> true, false, true));
        assertEquals(0, guide.page);
        assertEquals(hidden, guide.next);
    }

    @Test
    public void resumePairedSectorWithNewCreditsEvenWhenTheCableShortcutChanges() {
        CampusFeed run = pair(9, 30);
        CampusPlan plan = run.service.layout.plan;
        CampusTrace trace = CampusTrace.of(run, false);
        int part = CampusCrossing.FIRST;
        int zone = CampusCrossing.EAST;
        int sector = 77;
        CampusFloorBill bill = checkedSection(run, part);
        assertNull(CampusBuild.accepted(trace, bill, zone, sector));
        bill.check(SiteReservations.EMPTY, p -> 0);
        assertEquals(56, bill.count(run.sheet(), sector, zone).needed[CampusFloorBill.TOTAL]);
        assertNull(CampusBuild.accepted(trace, bill, CampusCrossing.WEST, sector));
        assertNull(CampusBuild.accepted(trace, bill, zone, 0));
        CampusBuild build = CampusBuild.accepted(trace, bill, zone, sector);
        assertNotNull(build);
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(ROOT.store(owner, plan));
        assertTrue(trace.remember(plan, owner));
        assertNull(CampusBuild.read(plan, owner));
        assertTrue(build.remember(plan, owner));
        assertTrue(
            CampusTrace.of(run, true)
                .remember(plan, owner));
        NBTTagCompound copy = (NBTTagCompound) owner.copy();
        CampusPlan saved = CampusPlan.read(copy, null);
        CampusBuild restored = CampusBuild.read(saved, copy);
        assertEquals(
            "F6 B",
            CampusTrace.read(saved, copy)
                .name());
        assertEquals("F6 A", restored.trace.name());
        assertEquals(part, restored.part);
        assertEquals(zone, restored.zone);
        assertEquals(sector, restored.sector);
        assertNull(CampusBuild.read(saved, new NBTTagCompound()));
        PacketBuffer wire = new PacketBuffer(Unpooled.buffer());
        restored.write(wire);
        assertEquals(51, wire.readableBytes());
        for (int n = 0; n < 51; n++) assertNull(CampusBuild.readWords(new PacketBuffer(wire.slice(0, n))));
        int[] words = CampusBuild.readWords(wire);
        assertFalse(wire.isReadable());
        wire.release();
        assertEquals(sector, CampusBuild.decode(saved, words).sector);
        assertNull(CampusBuild.decode(saved, new int[14]));
        for (int field : new int[] { 0, 1, 12, 13, 14 }) {
            int[] invalid = words.clone();
            invalid[field] = Integer.MAX_VALUE;
            assertNull(CampusBuild.decode(saved, invalid));
        }
        Survey page = run.service.layout.page;
        CampusFeed back = restored.trace.reopen(CampusPassage.street(saved, page, SiteReservations.EMPTY, 30, 0));
        assertNotNull(back);
        assertNull(back.floorBill());
        assertNull(back.sheet());
        Pos laid = pos(80, 80, 133);
        CampusFloorBill fresh = CampusFloorBill.design(back, false, restored.part);
        fresh.check(SiteReservations.EMPTY, p -> p.equals(laid) ? Cell.PAVING.ordinal() : 0);
        assertFalse(fresh.same(bill));
        Bill[] quotes = back.verifyAll(CampusSupplyTest::sample);
        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
        fresh.write(data);
        for (Bill b : quotes) b.write(data);
        for (Bill b : quotes) CampusRunSheet.write(data, b);
        back.receiveFloor(data, false, part, restored);
        data.release();
        assertTrue(back.floorBill().resume == restored);
        assertEquals(
            55,
            back.floorBill()
                .count(back.sheet(), restored.sector, restored.zone).needed[CampusFloorBill.TOTAL]);
        fresh.check(
            SiteReservations.EMPTY,
            p -> p.y == 80 && plan.sector(p.x, p.z) == sector ? Cell.PAVING.ordinal() : 0);
        assertTrue(fresh.containsWork(zone, sector, false));
        assertFalse(fresh.containsWork(zone, sector, true));
        assertNull(CampusBuild.accepted(trace, fresh, zone, sector));
        assertEquals(0, fresh.count(back.sheet(), sector, zone).needed[CampusFloorBill.TOTAL]);
        assertNotNull(fresh.count(back.sheet(), sector, zone).nextGap);
        CampusFloorBill denied = CampusFloorBill.design(back, false, part);
        denied.check(SiteReservations.EMPTY, p -> p.equals(laid) ? Cell.PRIVATE.ordinal() : 0);
        assertNull(CampusBuild.accepted(trace, denied, CampusCrossing.WEST, -1));
        assertNull(denied.count(back.sheet(), sector, zone));
        CampusPlan moved = saved.attach(page, saved.name, pair(14, 30).service.layout.plan.floors);
        assertTrue(saved.store(copy, moved));
        assertFalse(restored.remember(saved, copy));
        assertNull(CampusBuild.read(moved, copy));
        assertNull(CampusBuild.decode(moved, words));
        assertNull(restored.trace.reopen(CampusPassage.street(moved, page, SiteReservations.EMPTY, 30, 0)));
    }

    @Test
    public void completedZoneOffersAnotherZoneEvenInsideTheSameSector() {
        CampusFeed run = pair(9, 30);
        CampusFloorBill bill = checkedSection(run, CampusCrossing.FIRST);
        Pos east = pos(76, 80, 132);
        int sector = bill.plan.sector(east.x, east.z);
        bill.check(SiteReservations.EMPTY, p -> p.y != 80 || p.equals(east) ? 0 : Cell.EARTH.ordinal());
        CampusFloorBill.Count bridge = bill.count(run.sheet(), sector, CampusCrossing.LINK);
        assertNull(bridge.nextGap);
        assertEquals(16, bridge.present[CampusCrossing.LINK]);
        assertEquals(east, bill.onward(bridge, CampusCrossing.LINK));
        assertEquals(CampusCrossing.EAST, bill.pair.zone(bill.plan, east));
        assertNull(bill.onward(bill.count(run.sheet(), sector, CampusCrossing.EAST), CampusCrossing.EAST));
        bill.check(SiteReservations.EMPTY, p -> p.y == 80 ? Cell.PAVING.ordinal() : 0);
        assertNull(bill.onward(bill.count(run.sheet(), -1, CampusCrossing.LINK), CampusCrossing.LINK));
    }

    @Test
    public void gapsFollowOnlyTheActiveRoomStageAndSkipFinishedAndCableOnlySectors() {
        CampusFeed run = route(BUFFER, OUT, 4).connect(0, false);
        CampusTrace trace = CampusTrace.of(run, false);
        for (int stage : new int[] { CampusFloorBill.FRONT, CampusFloorBill.WHOLE, CampusFloorBill.BASE,
            CampusFloorBill.WALLS, CampusFloorBill.ROOF }) {
            CampusFloorBill bill = checkedSection(run, stage);
            bill.check(SiteReservations.EMPTY, p -> 0);
            CampusFloorBill.Count first = bill.count(run.sheet(), -1);
            assertNotNull(first.nextGap);
            int sector = first.nextSector;
            CampusBuild selected = CampusBuild.accepted(trace, bill, CampusCrossing.ALL, sector);
            assertNotNull(selected);
            assertEquals(stage, selected.part);
            assertNull(CampusBuild.accepted(trace, bill, CampusCrossing.EAST, sector));
            assertNotNull(CampusBuild.accepted(trace, bill, CampusCrossing.ALL, -1));
            assertNull(CampusBuild.accepted(trace, bill, CampusCrossing.ALL, CampusPlan.CENTER));
            assertTrue(bill.missing(bill.points.indexOf(first.nextGap), sector));
            bill.check(
                SiteReservations.EMPTY,
                p -> bill.plan.sector(p.x, p.z) == sector ? bill.targets.get(bill.points.indexOf(p))
                    .ordinal() : 0);
            CampusFloorBill.Count remaining = bill.count(run.sheet(), sector);
            assertEquals(remaining.needed[CampusFloorBill.RUN], remaining.needed[CampusFloorBill.TOTAL]);
            assertNotNull(remaining.nextGap);
            assertTrue(remaining.nextSector != sector);
            assertTrue(bill.missing(bill.points.indexOf(remaining.nextGap), remaining.nextSector));
            assertEquals(remaining.nextGap, bill.onward(remaining, CampusCrossing.ALL));
            assertNull(CampusBuild.accepted(trace, bill, CampusCrossing.ALL, sector));
        }
    }

    private static CampusFloorBill storey(CampusFeed feed, int page, java.util.function.ToIntFunction<Pos> sampleRoom) {
        return storey(feed, CampusCrossing.FIRST, page, sampleRoom);
    }

    private static CampusFloorBill storey(CampusFeed feed, int crossing, int page,
        java.util.function.ToIntFunction<Pos> sampleRoom) {
        CampusCrossing pair = CampusCrossing.select(feed, crossing);
        int part = CampusStorey.code(crossing, page);
        CampusStorey scan = new CampusStorey(pair, part);
        int ticks = 2 * CampusStorey.pages(pair);
        for (int tick = 1; tick <= ticks; tick++) {
            Set<Pos> seen = new HashSet<>();
            Bill[] lines = feed.verifyAll(p -> {
                assertTrue(seen.add(p));
                return sample(p);
            });
            assertNotNull(lines);
            CampusFloorBill bill = scan.advance(feed, false, part, SiteReservations.EMPTY, p -> {
                assertTrue(seen.add(p));
                return sampleRoom.applyAsInt(p);
            });
            assertTrue(seen.size() <= 1024);
            if (bill == null) continue;
            if (bill.status != CampusFloorBill.Status.CLEAR) {
                assertNull(bill.storey);
                return bill;
            }
            assertEquals(ticks, tick);
            assertEquals(part, bill.part);
            PacketBuffer out = new PacketBuffer(Unpooled.buffer());
            bill.write(out);
            int summary = out.writerIndex() - 26;
            int flags = out.getUnsignedShort(summary);
            out.setShort(summary, flags | 0x8000);
            assertNull(CampusFloorBill.read(feed, false, part, out));
            out.readerIndex(0);
            out.setShort(summary, flags);
            if (bill.pair.extra != null) {
                int added = summary - 2 * CampusStorey.KEEP;
                int cost = out.getUnsignedShort(added);
                out.setShort(added, 65535);
                assertNull(CampusFloorBill.read(feed, false, part, out));
                out.readerIndex(0);
                out.setShort(added, cost);
            }
            for (Bill line : lines) line.write(out);
            for (Bill line : lines) CampusRunSheet.write(out, line);
            assertTrue(out.readableBytes() <= 329);
            feed.receiveFloor(out, false, part);
            assertFalse(out.isReadable());
            out.release();
            CampusFloorBill client = feed.floorBill();
            assertNotNull(client);
            org.junit.Assert.assertArrayEquals(bill.storey.installed, client.storey.installed);
            org.junit.Assert.assertArrayEquals(bill.storey.needed, client.storey.needed);
            org.junit.Assert.assertArrayEquals(bill.storey.additional, client.storey.additional);
            assertFalse(bill.same(client));
            return bill;
        }
        throw new AssertionError("No complete storey");
    }

    @Test
    public void combinedStoreyCountsTheLinkRimsAndRoofsOnceAndSkipsTheFinishedDeck() {
        for (int height : new int[] { 4, 5, 32 }) {
            CampusFeed feed = pair(9, 30, height);
            CampusCrossing pair = CampusCrossing.select(feed, CampusCrossing.FIRST);
            Set<Pos> union = new HashSet<>();
            int count = CampusStorey.pages(pair);
            int missing = 0;
            for (int page = 0; page < count; page++) {
                CampusFloorBill bill = storey(feed, page, p -> p.y == 80 ? Cell.EARTH.ordinal() : 0);
                assertEquals(CampusFloorBill.Status.CLEAR, bill.status);
                assertEquals(1, bill.storey.next(-1, count));
                assertEquals(484, bill.storey.installed[CampusStorey.KEEP]);
                missing = bill.storey.total(false);
                CampusFloorBill.Count section = bill.count(feed.sheet(), -1);
                assertEquals(page == 0 ? 62 : 0, section.needed[CampusFloorBill.RUN]);
                for (int i = 0; i < bill.points.size(); i++) if (bill.targets.get(i) != Cell.AIR) {
                    Pos p = bill.points.get(i);
                    assertTrue(p.y >= bill.low && p.y <= bill.high);
                    assertTrue(union.add(p));
                }
            }
            int walls = 68 * (pair.west.height - 1) + 48 * (pair.east.height - 1) - 8;
            int roofs = (pair.west.height >= 4 ? 256 : 0) + (pair.east.height >= 4 ? 96 : 0);
            assertEquals(walls + roofs, missing);
            assertEquals(484 + missing, union.size());
            assertNull(CampusFloorBill.design(feed, false, CampusStorey.code(CampusCrossing.FIRST, count)));
        }
    }

    @Test
    public void pairedSlicePicksTheOtherHallWithoutShowingItsNeighboursOrSkippingDoorClearance() {
        CampusFeed feed = pair(9, 30);
        CampusFloorBill walls = storey(feed, 1, p -> 0);
        CampusRoomMap map = new CampusRoomMap(walls, -1);
        assertTrue(map.show(82));
        int marked = 0;
        for (int i = 0; i < walls.points.size(); i++) {
            Pos p = walls.points.get(i);
            if (p.y != 82 || walls.targets.get(i) == Cell.AIR) continue;
            assertEquals(i, map.pick(map.left + 4 * (p.x - map.west) + 2, map.top + 4 * (p.z - map.north) + 2));
            if (walls.pair.zone(walls.plan, p) != CampusCrossing.EAST) continue;
            int sector = walls.plan.sector(p.x, p.z);
            map.select(sector, CampusCrossing.EAST);
            CampusCourse course = new CampusCourse(walls, sector, CampusCrossing.EAST);
            assertTrue(course.startAt(82));
            assertTrue(course.refresh(walls::expected, j -> true, false));
            assertEquals(map.needed, course.visible.cardinality());
            assertEquals(i, course.at(p.x, p.y, p.z));
            assertTrue(course.visible.cardinality() <= 128);
            marked++;
        }
        assertEquals(46, marked);
        assertFalse(map.show(80));
        assertEquals(-1, map.pick(map.left - 1, map.top));
        assertEquals(
            CampusFloorBill.Status.CLASH,
            storey(feed, 1, p -> p.equals(pos(71, 82, 132)) ? Cell.BRICK.ordinal() : 0).status);
    }

    @Test
    public void unshownRoofRefusesPrivateOrMovingCreditEvenAtIdenticalTotals() {
        CampusFeed feed = pair(9, 30);
        CampusFloorBill roof = storey(feed, 2, p -> 0);
        int a = roof.targets.indexOf(Cell.GLASS), b = roof.targets.lastIndexOf(Cell.GLASS);
        assertTrue(a >= 0 && b > a);
        Pos first = roof.points.get(a), last = roof.points.get(b);
        CampusFloorBill before = storey(feed, 1, p -> p.equals(first) ? Cell.GLASS.ordinal() : 0);
        CampusFloorBill same = storey(feed, 1, p -> p.equals(first) ? Cell.GLASS.ordinal() : 0);
        CampusFloorBill moved = storey(feed, 1, p -> p.equals(last) ? Cell.GLASS.ordinal() : 0);
        assertTrue(before.same(same));
        assertEquals(before.storey.total(true), moved.storey.total(true));
        assertFalse(before.same(moved));
        int[] visit = { 0 };
        CampusFloorBill unstable = storey(feed, 1, p -> p.equals(first) && ++visit[0] == 2 ? Cell.GLASS.ordinal() : 0);
        assertEquals(CampusFloorBill.Status.UNKNOWN, unstable.status);
        for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE, Cell.UNSUPPORTED }) {
            CampusFloorBill denied = storey(feed, 1, p -> p.equals(first) ? cell.ordinal() : 0);
            assertEquals(CampusFloorBill.Status.UNKNOWN, denied.status);
            assertNull(denied.conflict);
            PacketBuffer out = new PacketBuffer(Unpooled.buffer());
            denied.write(out);
            assertEquals(2, out.readableBytes());
            assertEquals(roof.part, CampusFloorBill.read(feed, false, before.part, out).part);
            out.release();
        }
    }

    private static CampusFeed three(int height, int setback) {
        CampusRooms.Bay other = new CampusRooms.Bay(
            31,
            false,
            new CampusRooms.Room(0, 0, 18, 8, 0, 4),
            new CampusRooms.Room(setback, 10, 18 - setback, 8, 0, 14));
        return route(BUFFER, OUT, height, other, 30).connect(0, false);
    }

    private static CampusFeed four(int height, int origin, int slot) {
        CampusRooms.Bay west = new CampusRooms.Bay(
            30,
            false,
            new CampusRooms.Room(1, 0, 18, 8, 0, 4),
            new CampusRooms.Room(1, 10, 18, 8, 0, 14));
        CampusRooms.Bay east = new CampusRooms.Bay(
            31,
            false,
            new CampusRooms.Room(0, 0, 18, 8, 0, 4),
            new CampusRooms.Room(0, 10, 18, 8, 0, 14));
        return route(BUFFER, OUT, height, east, origin, west, slot).connect(0, false);
    }

    @Test
    public void twoIndependentCrossingsChargeTheirUnionAndOnlyTheIncreaseFromTheFirst() {
        for (int height : new int[] { 4, 32 }) for (int first : new int[] { 32, 33 }) {
            CampusFeed feed = four(height, 30, 0), other = four(height, 30, 1);
            int second = 65 - first, both = CampusStorey.combine(first, second, 1);
            CampusCrossing pair = CampusCrossing.select(feed, both);
            assertEquals(first == 32 ? "5+7/6+8" : "5+8/6+7", pair.numbers());
            Map<Pos, Cell> expected = new HashMap<>(), actual = new HashMap<>();
            Pos paid = pos(67, 80, 137), shared = pos(71, 80, 132);
            java.util.function.ToIntFunction<Pos> read = p -> p.equals(paid) ? Cell.PAVING.ordinal()
                : first == 33 && p.equals(shared) ? Cell.EARTH.ordinal() : 0;
            CampusFloorBill original = storey(feed, first, 0, read);
            CampusFloorBill deck = storey(feed, both, 0, read);
            assertEquals(CampusFloorBill.Status.CLEAR, deck.status);
            assertTrue(deck.points.contains(paid));
            assertEquals(first == 32 ? 1 : 2, deck.storey.total(true));
            assertEquals(1, deck.storey.installed[CampusStorey.STONE]);
            int duplicate = 0;
            for (int page = 0; page < CampusStorey.pages(pair); page++) {
                for (int i = 0; i < 2; i++) {
                    CampusFloorBill single = CampusFloorBill
                        .design(i == 0 ? feed : other, false, CampusStorey.code(i == 0 ? first : second, page));
                    assertEquals(CampusFloorBill.Status.CLEAR, single.status);
                    for (int k = 0; k < single.points.size(); k++) {
                        Cell target = single.targets.get(k);
                        if (target == Cell.AIR) continue;
                        Cell old = expected.putIfAbsent(single.points.get(k), target);
                        if (old != null) {
                            assertEquals(target, old);
                            duplicate++;
                        }
                    }
                }
                CampusFloorBill bill = CampusFloorBill.design(feed, false, CampusStorey.code(both, page));
                for (int k = 0; k < bill.points.size(); k++) if (bill.targets.get(k) != Cell.AIR)
                    assertNull(actual.put(bill.points.get(k), bill.targets.get(k)));
            }
            assertEquals(first == 32 ? 0 : 24, duplicate);
            assertEquals(expected, actual);
            assertEquals(actual.size(), deck.storey.total(false) + deck.storey.total(true));
            for (int i = 0; i < CampusStorey.KEEP; i++)
                assertEquals(deck.storey.needed[i] - original.storey.needed[i], deck.storey.additional[i]);
            assertEquals(62, deck.count(feed.sheet(), -1).needed[CampusFloorBill.RUN]);
        }
    }

    @Test
    public void secondPairRejectsMissingDoorsPrivateAndChangedWorkBeforeProjection() {
        CampusFeed feed = four(4, 30, 0);
        int code = CampusStorey.combine(33, 32, 1);
        assertNull(CampusCrossing.select(three(4, 0), code));
        assertNull(CampusCrossing.select(feed, CampusStorey.combine(32, 33, 0)));
        assertNull(CampusCrossing.select(feed, CampusStorey.combine(32, 34, 1)));
        CampusFloorBill before = storey(feed, code, 1, p -> 0);
        assertEquals(CampusFloorBill.Status.CLEAR, before.status);
        Pos common = pos(71, 81, 132);
        CampusFloorBill blocked = storey(feed, code, 1, p -> p.equals(common) ? Cell.BRICK.ordinal() : 0);
        assertEquals(CampusFloorBill.Status.CLASH, blocked.status);
        assertEquals(common, blocked.conflict);
        Pos changed = pos(56, 80, 138);
        CampusFloorBill hidden = storey(feed, code, 1, p -> p.equals(changed) ? Cell.PRIVATE.ordinal() : 0);
        assertEquals(CampusFloorBill.Status.UNKNOWN, hidden.status);
        assertNull(hidden.conflict);
        CampusFloorBill after = storey(feed, code, 1, p -> p.equals(changed) ? Cell.PAVING.ordinal() : 0);
        assertEquals(CampusFloorBill.Status.CLEAR, after.status);
        assertFalse(before.same(after));
        assertEquals(before.storey.additional[0] - 1, after.storey.additional[0]);
        assertTrue(before.same(storey(feed, code, 1, p -> 0)));
        int[] visits = { 0 };
        assertEquals(
            CampusFloorBill.Status.UNKNOWN,
            storey(feed, code, 1, p -> p.equals(changed) && ++visits[0] == 2 ? Cell.PAVING.ordinal() : 0).status);
    }

    @Test
    public void fourthRoomGuideRestoresOnlyItsOwnSectorFromEitherSide() {
        for (int origin : new int[] { 30, 31 }) {
            CampusFeed feed = four(4, origin, 0);
            int code = CampusStorey.combine(32, 33, 1), zone = CampusCrossing.FOURTH;
            CampusFloorBill bill = storey(feed, code, 1, p -> 0);
            assertEquals(CampusFloorBill.Status.CLEAR, bill.status);
            assertEquals(zone, bill.pair.splitZone(origin == 30 ? CampusCrossing.WEST : CampusCrossing.EAST));
            assertEquals(
                CampusCrossing.EXTRA,
                bill.pair.splitZone(origin == 31 ? CampusCrossing.WEST : CampusCrossing.EAST));
            int sector = bill.sectors(feed.sheet(), zone)
                .get(1);
            CampusCourse guide = new CampusCourse(bill, sector, zone);
            assertTrue(guide.refresh(bill::expected, i -> true, false));
            assertTrue(guide.remaining > 0);
            guide.visible.stream()
                .forEach(i -> {
                    Pos p = bill.points.get(i);
                    assertTrue(bill.pair.fourth.meets(p.x - bill.plan.west, p.z - bill.plan.north, 1, 1));
                    assertEquals(sector, bill.plan.sector(p.x, p.z));
                });
            CampusBuild build = CampusBuild.accepted(CampusTrace.of(feed, false), bill, zone, sector);
            assertNotNull(build);
            NBTTagCompound owner = new NBTTagCompound();
            assertTrue(ROOT.store(owner, bill.plan));
            assertTrue(build.remember(bill.plan, owner));
            CampusPlan saved = CampusPlan.read(owner, null);
            CampusBuild restored = CampusBuild.read(saved, owner);
            PacketBuffer out = new PacketBuffer(Unpooled.buffer());
            restored.write(out);
            assertEquals(CampusBuild.BYTES + 2, out.readableBytes());
            for (int n = 0; n < out.readableBytes(); n++)
                assertNull(CampusBuild.readWords(new PacketBuffer(out.slice(0, n))));
            CampusBuild decoded = CampusBuild.decode(saved, CampusBuild.readWords(out));
            out.release();
            assertEquals(bill.part, decoded.part);
            assertEquals(zone, decoded.zone);
            assertEquals(sector, decoded.sector);
        }
    }

    @Test
    public void twoOppositeDoorsShareOneHallStreetAndShaftAcrossEveryStage() {
        int group = CampusStorey.group(33, 32);
        assertEquals(group, CampusStorey.group(32, 33));
        assertNull(CampusFloorBill.design(pair(9, 30), false, group));
        for (int height : new int[] { 4, 5, 32 }) {
            CampusFeed feed = three(height, 0);
            Map<Pos, Cell> union = new HashMap<>();
            Set<Pos> actual = new HashSet<>();
            int pages = CampusStorey.pages(CampusCrossing.select(feed, group));
            int cable = 0, due = 0;
            for (int page = 0; page < pages; page++) {
                for (int door : new int[] { 32, 33 }) {
                    CampusFloorBill single = CampusFloorBill.design(feed, false, CampusStorey.code(door, page));
                    assertEquals(CampusFloorBill.Status.CLEAR, single.status);
                    for (int i = 0; i < single.points.size(); i++) {
                        Cell target = single.targets.get(i);
                        if (target == Cell.AIR) continue;
                        Cell prior = union.putIfAbsent(single.points.get(i), target);
                        assertTrue(prior == null || prior == target);
                    }
                }
                CampusFloorBill bill = storey(feed, group, page, p -> p.y == 80 ? Cell.EARTH.ordinal() : 0);
                assertEquals(CampusFloorBill.Status.CLEAR, bill.status);
                for (int i = 0; i < bill.points.size(); i++) {
                    if (bill.targets.get(i) == Cell.AIR) continue;
                    Pos p = bill.points.get(i);
                    assertTrue(actual.add(p));
                    assertEquals(union.get(p), bill.targets.get(i));
                }
                CampusFloorBill.Count count = bill.count(feed.sheet(), -1);
                cable += count.needed[CampusFloorBill.RUN];
                due = bill.storey.total(false);
                assertEquals(1, bill.storey.next(-1, pages));
                if (page == 0) {
                    assertEquals(324, count.present[CampusCrossing.WEST]);
                    assertEquals(144, count.present[CampusCrossing.EAST]);
                    assertEquals(144, count.present[CampusCrossing.EXTRA]);
                    assertEquals(actual.size(), bill.storey.installed[CampusStorey.KEEP]);
                }
            }
            assertEquals(62, cable);
            assertEquals(union.keySet(), actual);
            assertEquals(68 * (height - 1) + 96 * (height - 2) - 12 + 256 + (height > 4 ? 192 : 0), due);
        }
    }

    @Test
    public void thirdWorkshopHasItsOwnGuideAndUnsignedResumeEvenWithARecessedDoor() {
        CampusFeed feed = three(4, 2);
        int group = CampusStorey.group(32, 33);
        CampusFloorBill deck = storey(feed, group, 0, p -> 0);
        assertEquals(CampusCrossing.LINK, deck.pair.zone(deck.plan, pos(76, 80, 137)));
        assertEquals(CampusCrossing.EXTRA, deck.pair.zone(deck.plan, pos(78, 80, 137)));
        int sector = 77, zone = CampusCrossing.EXTRA;
        CampusFloorBill bill = storey(feed, group, 1, p -> 0);
        CampusRoomMap map = new CampusRoomMap(bill, sector, zone);
        assertTrue(map.show(82));
        CampusCourse guide = new CampusCourse(bill, sector, zone);
        assertTrue(guide.startAt(map.y));
        assertTrue(guide.refresh(bill::expected, i -> true, false));
        assertEquals(map.needed, guide.remaining);
        assertTrue(guide.remaining > 0);
        guide.visible.stream()
            .forEach(i -> {
                Pos p = bill.points.get(i);
                assertTrue(bill.pair.extra.meets(p.x - bill.plan.west, p.z - bill.plan.north, 1, 1));
                assertEquals(sector, bill.plan.sector(p.x, p.z));
            });
        CampusTrace trace = CampusTrace.of(feed, false);
        CampusBuild build = CampusBuild.accepted(trace, bill, zone, sector);
        assertNotNull(build);
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(ROOT.store(owner, bill.plan));
        assertTrue(build.remember(bill.plan, owner));
        CampusPlan saved = CampusPlan.read(owner, null);
        CampusBuild restored = CampusBuild.read(saved, owner);
        PacketBuffer out = new PacketBuffer(Unpooled.buffer());
        restored.write(out);
        assertEquals(51, out.readableBytes());
        CampusBuild decoded = CampusBuild.decode(saved, CampusBuild.readWords(out));
        out.release();
        assertEquals(bill.part, decoded.part);
        assertEquals(zone, decoded.zone);
        assertEquals(sector, decoded.sector);
        assertNull(CampusBuild.accepted(trace, storey(feed, group, 2, p -> 0), zone, sector));
    }

    @Test
    public void eitherLinkCanStopTheEntireBillOrInvalidateTheOtherWorkshopsGuide() {
        CampusFeed feed = three(4, 0);
        int group = CampusStorey.group(32, 33);
        CampusFloorBill before = storey(feed, group, 1, p -> 0);
        for (int z : new int[] { 127, 137 }) {
            Pos pad = pos(74, 80, z), guard = pos(74, 81, z);
            CampusFloorBill hidden = storey(feed, group, 1, p -> p.equals(guard) ? Cell.PRIVATE.ordinal() : 0);
            assertEquals(CampusFloorBill.Status.UNKNOWN, hidden.status);
            assertNull(hidden.conflict);
            assertNull(hidden.count(feed.sheet(), -1));
            assertFalse(before.same(hidden));
            CampusFloorBill blocked = storey(feed, group, 1, p -> p.equals(guard) ? Cell.BRICK.ordinal() : 0);
            assertEquals(CampusFloorBill.Status.CLASH, blocked.status);
            assertEquals(guard, blocked.conflict);
            int[] visit = { 0 };
            CampusFloorBill changed = storey(
                feed,
                group,
                1,
                p -> p.equals(pad) && ++visit[0] == 2 ? Cell.EARTH.ordinal() : 0);
            assertEquals(CampusFloorBill.Status.UNKNOWN, changed.status);
            CampusFloorBill later = storey(feed, group, 1, p -> p.equals(pad) ? Cell.EARTH.ordinal() : 0);
            assertFalse(before.same(later));
            PacketBuffer out = new PacketBuffer(Unpooled.buffer());
            hidden.write(out);
            assertNull(CampusFloorBill.read(feed, false, CampusStorey.group(32, 34), out));
            out.release();
        }
    }
}
