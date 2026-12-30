package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusDeckSync.Request;
import com.gtie.forge.CampusFacade.Choice;
import com.gtie.forge.CampusFacade.Section;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusTrim.Pass;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusFacadeTest {

    private static final CampusPlan START = CampusPlan.start(new Pos(0, -1, 80, -97));
    private static final Choice WEST = new Choice(30, 0, 0, Finish.BRICK);

    private static CampusFloors pinned(int height) {
        CampusFloors floors = CampusFloors.EMPTY.edit(0, "Shop", 80, height);
        Bay bay = CampusRooms.layout(floors, 30)
            .window(0, 1).bay.edit(0, Action.PIN).bay;
        if (!bay.room(0)
            .alongX()) bay = bay.edit(0, Action.REROUTE).bay;
        return floors.patch(30, bay);
    }

    private static CampusFacade wall(CampusFloors floors, Choice choice, Map<Pos, Cell> world) {
        CampusLayout.Part room = CampusRooms.layout(floors, choice.bay)
            .part(floors, choice.slot, false);
        int x = START.west + CampusAvenue.insideX(room), z = START.north + room.z;
        Survey page = Survey.capture(
            new Pos(0, x - 1, 80, z - 1),
            new Pos(0, x + 1, 91, z + room.depth),
            pos -> world.getOrDefault(pos, pos.y == 80 ? Cell.EARTH : Cell.AIR));
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(START.store(owner, START.attach(page, "Works", floors)));
        return CampusFacade.select(CampusPlan.read((NBTTagCompound) owner.copy(), null), page, choice);
    }

    private static CampusPanels panel(CampusFacade wall, int section) {
        CampusLayout layout = new CampusLayout(wall.plan, wall.plan.floors, wall.page, SiteReservations.EMPTY);
        for (CampusLayout.Part p : layout.parts)
            if (p.room() && p.bay != null && p.bay.id == wall.choice.bay && p.slot == wall.choice.slot)
                return new CampusPanels(layout, p, section);
        throw new AssertionError("Panel missing");
    }

    private static CampusFacade threshold(int bayId, int height) {
        CampusFloors floors = CampusFloors.EMPTY.edit(0, "Hall", 80, height);
        Bay bay = CampusRooms.layout(floors, bayId)
            .edit(0, Action.PIN).bay;
        if (!bay.room(0)
            .alongX()) bay = bay.edit(0, Action.REROUTE).bay;
        return wall(floors.patch(bayId, bay), new Choice(bayId, 0, 0, CampusFacade.finish(bay, 0)), new HashMap<>());
    }

    private static CampusFacade aisle(CampusFacade wall, Map<Pos, Cell> world) {
        CampusWorkshopWalk walk = new CampusWorkshopWalk(new CampusThreshold(panel(wall, 0)), 0, null);
        Survey page = Survey.capture(
            new Pos(0, walk.west(), wall.y - 1, wall.z - 1),
            new Pos(0, walk.east(), walk.top(), wall.z + wall.room.depth),
            p -> world.getOrDefault(p, p.y == wall.y - 1 ? Cell.EARTH : Cell.AIR));
        return CampusFacade.select(wall.plan, page, wall.choice);
    }

    private static CampusFacade automatic(int bay) {
        CampusFloors levels = CampusFloors.EMPTY.edit(0, "Glass", 80, 6)
            .style(7, CampusStyle.TERRACES);
        Bay generated = CampusRooms.layout(levels, bay);
        return wall(levels, new Choice(bay, 0, 0, CampusFacade.finish(generated, 0)), new HashMap<>());
    }

    private static CampusFacade fitted(int id, int side) {
        CampusFacade original = automatic(id);
        CampusBench bench = new CampusBench(new CampusThreshold(panel(original, 0)), 0, side, null);
        assertNotNull(bench.reason, bench.proposal);
        return wall(bench.proposal, original.choice, new HashMap<>());
    }

    private static Choice deskChoice(CampusFacade base, int side) {
        return new Choice(base.choice.bay, 0, side, CampusFacade.finish(base.room.bay, 0), Section.DESK);
    }

    private static CampusFacade paired(int bay) {
        CampusFacade north = fitted(bay, 0);
        CampusPanels sheet = panel(north, 0);
        CampusBench south = new CampusBench(new CampusThreshold(sheet), 1, 1, null);
        CampusFacade fitted = wall(south.apply(sheet.layout), north.choice, new HashMap<>());
        return aisle(fitted, new HashMap<>());
    }

    private static Choice both(CampusFacade base) {
        Choice one = deskChoice(base, 0);
        return new Choice(one.bay, one.slot, 0, one.material, Section.DESKS);
    }

    private static CampusFacade workshop(int id, int rack, int benches, boolean pinned) {
        CampusFloors floors = CampusFloors.EMPTY.edit(0, "Shop", 80, 6);
        Bay bay = new Bay(
            id,
            false,
            new CampusRooms.Room(1, 1, 18, 8, 0, pinned ? 5 : 0).withBenches(benches)
                .withRack(rack),
            new CampusRooms.Room(1, 11, 18, 8, 0, 15));
        assertTrue(bay.valid(floors));
        return wall(floors.patch(id, bay), new Choice(id, 0, 0, CampusFacade.finish(bay, 0)), new HashMap<>());
    }

    @Test
    public void rackPlacementKeepsBothDesksAndRequiresAnUnlockedClearWall() {
        for (int id : new int[] { 30, 31 }) {
            CampusFacade empty = workshop(id, 0, 0, false);
            CampusPanels source = panel(empty, 0);
            CampusPanels entrance = panel(workshop(id, 0, 0, true), 0);
            CampusBench kit = new CampusBench(new CampusThreshold(entrance), 0, 0, null, source, true, true);
            assertTrue(kit.partial);
            assertNotNull(kit.reason, kit.proposal);
            assertTrue(
                kit.proposal.rooms.find(id)
                    .same(workshop(id, 1, 3, true).room.bay));
            assertNull(kit.apply(entrance.layout));
            CampusFacade fixed = workshop(id, 1, 3, true);
            assertFalse(
                CampusLayout
                    .allowed(fixed.plan, fixed.page, SiteReservations.EMPTY, workshop(id, 2, 3, false).plan.floors));
            CampusPanels locked = panel(fixed, 0);
            assertNull(new CampusBench(new CampusThreshold(locked), 0, 1, null, locked, false, true).proposal);
            CampusFacade full = aisle(fixed, new HashMap<>());
            CampusLayout layout = new CampusLayout(full.plan, full.plan.floors, full.page, SiteReservations.EMPTY);
            CampusLayout.Part p = full.room;
            Pos south = new Pos(0, START.west + p.x + CampusRack.left(p), p.y + 2, START.north + p.z + p.depth - 3);
            CampusFloors move = workshop(id, 2, 3, true).plan.floors;
            CampusFacade free = workshop(id, 1, 3, false);
            assertTrue(CampusLayout.allowed(free.plan, layout.page, SiteReservations.EMPTY, move));
            for (Cell cell : new Cell[] { Cell.BLOCK, Cell.ACTIVE, Cell.PRIVATE, Cell.UNKNOWN }) {
                Map<Pos, Cell> change = new HashMap<>();
                change.put(south, cell);
                Survey blocked = aisle(fixed, change).page;
                assertFalse(CampusLayout.allowed(free.plan, blocked, SiteReservations.EMPTY, move));
            }
            assertEquals(3, free.room.bay.fittings(0, 3, 0, 0).bay.room(0).benches);
            assertFalse(CampusRack.fits(15, 8));
            assertFalse(CampusRack.fits(16, 7));
        }
    }

    @Test
    public void rackTagRequiresTwoMatchingFieldsAndAnExactServerRequest() {
        CampusFacade blank = workshop(30, 0, 0, true);
        byte[] old = blank.plan.floors.encode();
        org.junit.Assert.assertArrayEquals(
            old,
            CampusFloors.decode(old)
                .encode());
        for (int side = 0; side < 2; side++) {
            CampusFacade base = workshop(30, side + 1, 0, true);
            byte[] bytes = base.plan.floors.encode();
            assertEquals(old.length, bytes.length);
            assertEquals(
                side + 1,
                CampusFloors.decode(bytes).rooms.find(30)
                    .room(0).rack);
            int delta = 0;
            for (int i = 0; i < bytes.length; i++) {
                if (bytes[i] == old[i]) continue;
                delta++;
                byte[] bad = bytes.clone();
                bad[i] = old[i];
                assertNull(CampusFloors.decode(bad));
            }
            assertEquals(2, delta);
            Choice choice = new Choice(30, 0, side, base.choice.material, Section.RACK);
            assertNull(CampusFacade.select(blank.plan, blank.page, choice));
            assertNull(
                CampusFacade
                    .select(base.plan, base.page, new Choice(30, 0, 1 - side, base.choice.material, Section.RACK)));
            assertNull(CampusFacade.select(base.plan, base.page, choice).frame);
            CampusFacade full = aisle(base, new HashMap<>());
            CampusThreshold door = new CampusThreshold(panel(base, 0));
            CampusPaneBookmark mark = new CampusPaneBookmark(
                new CampusPaneScope(base, 0),
                80,
                door.state(),
                new CampusWorkshopWalk(door, 0, null),
                side,
                0,
                false,
                true);
            assertNull(mark.resolve(blank.plan, full.page));
            assertNull(mark.resolve(base.plan, base.page));
            assertNotNull(mark.resolve(base.plan, full.page));
            Request check = new Request(15, 1, null, null, choice, false);
            PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
            try {
                check.write(packet);
                assertEquals(16, packet.readableBytes());
                Request guide = CampusDeckSync.decode(8, packet);
                assertTrue(guide.project && guide.matches(check));
                assertFalse(guide.matches(new Request(15, 1, null, null, deskChoice(base, side), false)));
                packet.readerIndex(0);
                packet.setByte(14, Section.RACK.code << 4 | 2);
                assertNull(CampusDeckSync.decode(8, packet));
            } finally {
                packet.release();
            }
        }
    }

    @Test
    public void rackCreditsOnlyExactTargetsAndStopsForAnyOfEightPaths() {
        for (int id : new int[] { 30, 31 }) for (int side = 0; side < 2; side++) {
            CampusFacade base = aisle(workshop(id, side + 1, 3, true), new HashMap<>());
            CampusFacade rack = CampusFacade
                .select(base.plan, base.page, new Choice(id, 0, side, base.choice.material, Section.RACK));
            Map<Pos, Integer> reads = new HashMap<>();
            Bill bill = rack.review(SiteReservations.EMPTY, p -> {
                assertNull(reads.put(p, 1));
                return rack.snapshot(p);
            });
            assertEquals(Issue.CLEAR, bill.issue);
            assertTrue(reads.size() <= 1024);
            assertEquals(8, bill.missing.size());
            assertEquals(2, bill.glass);
            assertEquals(2, bill.lamps);
            CampusFacade pair = CampusFacade.select(base.plan, base.page, both(base));
            for (Point point : pair.points) for (Point item : rack.points) assertFalse(item.pos.equals(point.pos));
            rack.desk.first = 1;
            Pos glass = rack.points.get(1).pos;
            Bill live = rack.inspect(p -> p.equals(glass) ? Cell.GLASS.ordinal() : rack.snapshot(p), false);
            assertEquals(1, live.done);
            assertEquals(7, live.missing.size());
            assertEquals(rack.points.get(2), live.missing.get(0));
            assertEquals(
                Issue.LOCK,
                rack.review(
                    SiteReservations.EMPTY.with(rack.frame, false),
                    p -> { throw new AssertionError(); }).issue);
            for (int route = 0; route < 8; route++) {
                Pos end = rack.desk.floor(route, rack.desk.steps(route));
                Pos high = new Pos(0, end.x, end.y + 2, end.z);
                assertEquals(
                    Issue.RESCAN,
                    rack.review(
                        SiteReservations.EMPTY,
                        p -> p.equals(high) ? Cell.BLOCK.ordinal() : rack.snapshot(p)).issue);
                Bill stop = rack.inspect(p -> p.equals(high) ? Cell.BLOCK.ordinal() : rack.snapshot(p), false);
                assertEquals(Issue.HEIGHT, stop.issue);
                assertTrue(stop.missing.isEmpty());
            }
            for (Cell danger : new Cell[] { Cell.UNKNOWN, Cell.ACTIVE, Cell.PRIVATE }) {
                assertEquals(
                    Issue.LOCK,
                    rack.inspect(p -> p.equals(glass) ? danger.ordinal() : rack.snapshot(p), false).issue);
            }
        }
    }

    @Test
    public void twoDeskApprovalRequiresBothSavedWallsAndAnExactRequest() {
        CampusFacade base = paired(30);
        Choice choice = both(base);
        for (int side = 0; side < 2; side++) {
            CampusFacade one = fitted(30, side);
            assertNull(CampusFacade.select(one.plan, one.page, choice));
        }
        CampusFacade small = wall(base.plan.floors, base.choice, new HashMap<>());
        assertNull(CampusFacade.select(small.plan, small.page, choice).frame);
        CampusThreshold door = new CampusThreshold(panel(base, 0));
        CampusWorkshopWalk walk = new CampusWorkshopWalk(door, 0, null);
        CampusPaneBookmark pair = new CampusPaneBookmark(
            new CampusPaneScope(base, 0),
            80,
            door.state(),
            walk,
            1,
            0,
            true);
        assertTrue(pair.bothDesks);
        assertTrue(pair.active(1280));
        assertFalse(pair.active(1281));
        assertNull(pair.resolve(base.plan, small.page));
        assertNotNull(pair.resolve(base.plan, base.page));
        assertNull(pair.resolve(fitted(30, 0).plan, base.page));
        Request check = new Request(15, 1, null, null, choice, false);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            check.write(packet);
            assertEquals(16, packet.readableBytes());
            Request guide = CampusDeckSync.decode(8, packet);
            assertTrue(guide.project && guide.matches(check));
            for (int side = 0; side < 2; side++) {
                Request one = new Request(15, 1, null, null, deskChoice(base, side), false);
                assertFalse(guide.matches(one));
                assertFalse(one.matches(check));
            }
            assertFalse(guide.matches(new Request(16, 1, null, null, choice, false)));
            packet.readerIndex(0);
            packet.setByte(14, Section.DESKS.code << 4 | 1);
            assertNull(CampusDeckSync.decode(8, packet));
        } finally {
            packet.release();
        }
    }

    @Test
    public void sixDeskPathsShareOneBoundedInspectionAndStopOnHiddenFaults() {
        for (int id : new int[] { 30, 31 }) {
            CampusFacade base = paired(id);
            CampusFacade both = CampusFacade.select(base.plan, base.page, both(base));
            CampusDesk desk = both.desk;
            assertNotNull(both.frame);
            Map<Pos, Integer> reads = new HashMap<>();
            Bill quote = both.review(SiteReservations.EMPTY, p -> {
                assertNull(reads.put(p, 1));
                return both.snapshot(p);
            });
            assertEquals(Issue.CLEAR, quote.issue);
            assertTrue(reads.size() <= 1024);
            AtomicInteger separate = new AtomicInteger();
            for (int side = 0; side < 2; side++) {
                CampusFacade one = CampusFacade.select(base.plan, base.page, deskChoice(base, side));
                assertEquals(Issue.CLEAR, one.review(SiteReservations.EMPTY, p -> {
                    separate.incrementAndGet();
                    return one.snapshot(p);
                }).issue);
            }
            assertTrue(reads.size() < separate.get());
            for (int route = 0; route < 6; route++) {
                Pos floor = desk.floor(route, desk.steps(route));
                assertEquals(desk.floor(route % 2, 0), desk.floor(route, 0));
                assertTrue(reads.containsKey(floor));
                Pos low = new Pos(0, floor.x, floor.y + 2, floor.z);
                assertEquals(
                    Issue.RESCAN,
                    both.review(
                        SiteReservations.EMPTY,
                        p -> p.equals(low) ? Cell.BLOCK.ordinal() : both.snapshot(p)).issue);
                Bill fail = both.inspect(p -> p.equals(low) ? Cell.BLOCK.ordinal() : both.snapshot(p), false);
                assertEquals(Issue.HEIGHT, fail.issue);
                assertEquals(low, fail.problem);
                assertTrue(desk.visible(fail).missing.isEmpty());
                assertEquals(0, fail.done);
                assertEquals(
                    Issue.SUPPORT,
                    both.inspect(p -> p.equals(floor) ? Cell.AIR.ordinal() : both.snapshot(p), false).issue);
            }
            assertEquals(
                Issue.LOCK,
                both.review(
                    SiteReservations.EMPTY.with(both.frame, false),
                    p -> { throw new AssertionError(); }).issue);
            Pos other = both.points.get(2 * desk.span).pos;
            for (Cell forbidden : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.ACTIVE }) {
                Bill fail = both.inspect(p -> p.equals(other) ? forbidden.ordinal() : both.snapshot(p), false);
                assertEquals(Issue.LOCK, fail.issue);
                assertTrue(desk.visible(fail).missing.isEmpty());
            }
        }
    }

    @Test
    public void deskStagesPartitionTheWholeQuoteAndAdvanceOnlyAfterExactPlacement() {
        for (int id : new int[] { 30, 31 }) {
            CampusFacade base = paired(id);
            CampusFacade pair = CampusFacade.select(base.plan, base.page, both(base));
            CampusDesk desk = pair.desk;
            assertEquals(16, pair.points.size());
            Map<Pos, Cell> world = new HashMap<>();
            world.put(pair.points.get(0).pos, pair.points.get(0).target);
            world.put(pair.points.get(12).pos, Cell.GLOW);
            Bill bill = pair.inspect(
                p -> world.containsKey(p) ? world.get(p)
                    .ordinal() : pair.snapshot(p),
                false);
            assertEquals(2, bill.done);
            assertEquals(7, bill.solids());
            assertEquals(4, bill.glass);
            assertEquals(3, bill.lamps);
            int count = 0;
            for (CampusDesk.Stage stage : desk.stages) {
                count += stage.pending(bill);
                for (Point p : stage.points) {
                    assertEquals(stage.sector, pair.plan.sector(p.pos.x, p.pos.z));
                    assertEquals(stage.side, pair.points.indexOf(p) / (2 * desk.span));
                }
            }
            assertEquals(bill.missing.size(), count);
            for (Point focus : bill.missing) {
                desk.first = pair.points.indexOf(focus);
                Bill live = pair.inspect(
                    p -> world.containsKey(p) ? world.get(p)
                        .ordinal() : pair.snapshot(p),
                    false);
                assertEquals(2, live.done);
                assertEquals(focus, live.missing.get(0));
                assertEquals(14, live.missing.size());
                Bill part = desk.visible(live);
                assertEquals(
                    desk.stage(focus)
                        .pending(live),
                    part.missing.size());
                for (Point point : part.missing) assertEquals(desk.stage(focus), desk.stage(point));
            }
            for (int i = 0; i < 2; i++) {
                Bill live = pair.inspect(
                    p -> world.containsKey(p) ? world.get(p)
                        .ordinal() : pair.snapshot(p),
                    false);
                assertEquals(1 - i, desk.stage(live.missing.get(0)).side);
                for (Point point : live.missing)
                    if (desk.stage(point).side == 1 - i) world.put(point.pos, point.target);
            }
            Bill done = pair.inspect(
                p -> world.containsKey(p) ? world.get(p)
                    .ordinal() : pair.snapshot(p),
                false);
            assertEquals(16, done.done);
            assertTrue(desk.visible(done).missing.isEmpty());
            Pos hidden = pair.points.get(0).pos;
            Pos support = new Pos(0, hidden.x, hidden.y - 1, hidden.z);
            Bill lost = pair.inspect(
                p -> p.equals(support) ? Cell.AIR.ordinal()
                    : world.containsKey(p) ? world.get(p)
                        .ordinal() : pair.snapshot(p),
                false);
            assertEquals(Issue.SUPPORT, lost.issue);
            assertTrue(lost.missing.isEmpty());
            assertEquals(0, lost.done);
        }
    }

    @Test
    public void deskRequiresTheSavedSideAndFinishAndBothApproachesAfterResurvey() {
        for (int id : new int[] { 30, 31 }) for (int side = 0; side <= 1; side++) {
            CampusFacade base = fitted(id, side);
            Choice choice = deskChoice(base, side);
            assertNull(CampusFacade.select(automatic(id).plan, base.page, choice));
            assertNull(CampusFacade.select(base.plan, base.page, deskChoice(base, 1 - side)));
            assertNull(
                CampusFacade.select(
                    base.plan,
                    base.page,
                    new Choice(
                        id,
                        0,
                        side,
                        choice.material == Finish.BRICK ? Finish.QUARTZ : Finish.BRICK,
                        Section.DESK)));
            CampusFacade narrow = CampusFacade.select(base.plan, base.page, choice);
            assertNull(narrow.frame);
            assertEquals(
                Issue.MARGIN,
                narrow.review(SiteReservations.EMPTY, pos -> { throw new AssertionError(); }).issue);
            CampusThreshold door = new CampusThreshold(panel(base, 0));
            CampusWorkshopWalk walk = new CampusWorkshopWalk(door, 1, null);
            CampusPaneBookmark pin = new CampusPaneBookmark(
                new CampusPaneScope(base, door.sheet.panel(door.first)),
                60,
                door.state(),
                walk,
                side,
                1);
            assertFalse(pin.fits(base.page));
            assertEquals(side, pin.deskSide);
            assertEquals(1, pin.deskLane);
            CampusFacade wide = aisle(base, new HashMap<>());
            assertNotNull(pin.resolve(base.plan, wide.page));
            assertNull(pin.resolve(START, wide.page));
            CampusFacade desk = CampusFacade.select(base.plan, wide.page, choice);
            assertNotNull(desk.frame);
            assertEquals(walk.west(), desk.minX());
            assertEquals(walk.east(), desk.maxX());
            assertEquals(walk.top(), desk.desk.top);
            assertEquals(8, desk.points.size());
            AtomicInteger reads = new AtomicInteger();
            Bill quote = desk.review(SiteReservations.EMPTY, p -> {
                reads.incrementAndGet();
                return desk.snapshot(p);
            });
            assertTrue(reads.get() > 72 && reads.get() <= 1024);
            assertEquals(Issue.CLEAR, quote.issue);
            assertEquals(4, quote.solids());
            assertEquals(2, quote.glass);
            assertEquals(2, quote.lamps);
            assertEquals(0, quote.done);
            for (int lane = 0; lane < 2; lane++) {
                CampusWorkshopWalk path = new CampusWorkshopWalk(
                    new CampusThreshold(panel(wide, 0)),
                    lane,
                    null,
                    1 << side,
                    side);
                assertTrue(path.reached());
                assertEquals(path.path.size() - 1, desk.desk.steps(lane));
                Pos start = door.floor(lane);
                assertEquals(start, desk.desk.floor(lane, 0));
                assertEquals(path.desk, desk.desk.floor(lane, desk.desk.steps(lane)));
                Pos block = new Pos(0, start.x, start.y + 2, start.z);
                Bill changed = desk
                    .review(SiteReservations.EMPTY, p -> p.equals(block) ? Cell.BLOCK.ordinal() : desk.snapshot(p));
                assertEquals(Issue.RESCAN, changed.issue);
                Bill stop = desk.inspect(p -> p.equals(block) ? Cell.BLOCK.ordinal() : desk.snapshot(p), false);
                assertEquals(Issue.HEIGHT, stop.issue);
                assertEquals(block, stop.problem);
                assertEquals(0, stop.done);
                assertTrue(stop.missing.isEmpty());
            }
            SiteReservations site = SiteReservations.EMPTY.with(desk.frame, false);
            assertEquals(Issue.LOCK, desk.review(site, p -> { throw new AssertionError(); }).issue);
            PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
            Request request = new Request(2, 4, null, null, choice, false);
            request.write(packet);
            assertEquals(16, packet.readableBytes());
            Request guide = CampusDeckSync.decode(8, packet);
            assertTrue(guide.matches(request));
            assertFalse(guide.matches(new Request(2, 5, null, null, deskChoice(base, 1 - side), false)));
            packet.clear();
            request.write(packet);
            packet.setByte(14, Section.DESK.code << 4 | 2);
            assertNull(CampusDeckSync.decode(7, packet));
        }
    }

    @Test
    public void deskCreditsOnlyExactBlocksAndDropsAllCreditOnUnsafeChanges() {
        CampusFacade base = fitted(30, 0);
        Choice choice = deskChoice(base, 0);
        Map<Pos, Cell> world = new HashMap<>();
        CampusFacade empty = CampusFacade.select(base.plan, aisle(base, world).page, choice);
        Point bottom = empty.points.get(0), glass = empty.points.get(5);
        world.put(bottom.pos, bottom.target);
        world.put(glass.pos, Cell.GLASS);
        CampusFacade desk = CampusFacade.select(base.plan, aisle(base, world).page, choice);
        Bill bill = desk.review(SiteReservations.EMPTY, desk::snapshot);
        assertEquals(Issue.CLEAR, bill.issue);
        assertEquals(2, bill.done);
        assertEquals(6, bill.missing.size());
        assertEquals(3, bill.solids());
        assertEquals(1, bill.glass);
        assertEquals(2, bill.lamps);
        desk.desk.first = 3;
        Bill ordered = desk.inspect(desk::snapshot, false);
        assertEquals(desk.points.get(3), ordered.missing.get(0));
        assertEquals(bill.done, ordered.done);
        assertEquals(bill.missing.size(), ordered.missing.size());
        assertTrue(ordered.missing.containsAll(bill.missing));
        for (Point point : bill.missing) world.put(point.pos, point.target);
        Bill complete = desk.inspect(
            p -> world.containsKey(p) ? world.get(p)
                .ordinal() : desk.snapshot(p),
            false);
        assertEquals(Issue.CLEAR, complete.issue);
        assertEquals(8, complete.done);
        assertTrue(complete.missing.isEmpty());
        Pos support = new Pos(0, bottom.pos.x, bottom.pos.y - 1, bottom.pos.z);
        assertEquals(
            Issue.SUPPORT,
            desk.inspect(p -> p.equals(support) ? Cell.AIR.ordinal() : desk.snapshot(p), false).issue);
        for (Cell cell : new Cell[] { Cell.BLOCK, Cell.BLUE_GLASS, Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE,
            Cell.UNSUPPORTED }) {
            Bill stop = desk.inspect(p -> p.equals(glass.pos) ? cell.ordinal() : desk.snapshot(p), false);
            assertEquals(CampusLayout.protectedCell(cell) ? Issue.LOCK : Issue.FLOOR, stop.issue);
            assertEquals(glass.pos, stop.problem);
            assertEquals(0, stop.done);
            assertTrue(stop.missing.isEmpty());
        }
        Pos margin = new Pos(0, bottom.pos.x - 1, bottom.pos.y, bottom.pos.z);
        assertEquals(
            Issue.LOCK,
            desk.inspect(p -> p.equals(margin) ? Cell.PRIVATE.ordinal() : desk.snapshot(p), false).issue);
    }

    @Test
    public void benchFitsOneSideOnlyAndSurvivesPacketAndSavedProject() {
        for (int id : new int[] { 30, 31 }) {
            CampusFacade facade = automatic(id);
            CampusPanels sheet = panel(facade, 0);
            CampusThreshold door = new CampusThreshold(sheet);
            byte[] old = sheet.layout.floors.encode();
            CampusBench north = new CampusBench(door, 0, 0, null);
            assertTrue(north.partial);
            assertEquals(4, north.width(0));
            assertEquals(3, north.width(north.mask));
            assertNull(north.apply(panel(facade, 0).layout));
            north.preview = false;
            assertNull(north.apply(sheet.layout));
            north.preview = true;
            CampusFloors next = north.apply(sheet.layout);
            assertNotNull(north.reason, next);
            Bay fitted = next.rooms.find(id);
            assertEquals(1, fitted.room(0).benches);
            assertTrue(
                sheet.room.bay.room(1)
                    .same(fitted.room(1)));
            assertTrue(java.util.Arrays.equals(old, sheet.layout.floors.encode()));
            assertTrue(
                java.util.Arrays.equals(
                    old,
                    CampusFloors.decode(old)
                        .encode()));
            CampusFacade loaded = wall(next, facade.choice, new HashMap<>());
            assertEquals(1, loaded.room.roomData().benches);
            CampusPanels restored = panel(loaded, 0);
            CampusBench south = new CampusBench(new CampusThreshold(restored), 1, 1, null);
            CampusFloors both = south.apply(restored.layout);
            assertNotNull(south.reason, both);
            assertEquals(
                3,
                both.rooms.find(id)
                    .room(0).benches);
            assertEquals(2, south.width(south.mask));
            assertEquals(next.encode().length, both.encode().length);
            PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
            try {
                buf.writeLong(14);
                PlatformBook.writeName(buf, "Glass");
                both.write(buf);
                assertTrue(java.util.Arrays.equals(both.encode(), CampusSync.decode(2, buf).floors.encode()));
            } finally {
                buf.release();
            }
            CampusBench clear = new CampusBench(new CampusThreshold(restored), 1, 0, null);
            assertTrue(
                java.util.Arrays.equals(
                    old,
                    clear.apply(restored.layout)
                        .encode()));
        }
    }

    @Test
    public void furnitureTagsRequireBothBytesAndNeverChangeAPinnedRoom() {
        CampusFacade facade = automatic(30);
        CampusFloors base = facade.plan.floors;
        Bay first = CampusRooms.layout(base, 30);
        Bay north = first.benches(0, 1, 0).bay;
        byte[] tagged = base.patch(30, north)
            .encode();
        byte[] old = base.patch(30, first)
            .encode();
        assertEquals(old.length, tagged.length);
        int differences = 0;
        for (int i = 0; i < tagged.length; i++) if (old[i] != tagged[i]) {
            differences++;
            byte[] bad = tagged.clone();
            bad[i] = old[i];
            assertNull(CampusFloors.decode(bad));
        }
        assertEquals(2, differences);
        Bay pinned = north.edit(0, Action.PIN).bay;
        assertEquals("pinned", pinned.benches(0, 2, 0).error);
        assertFalse(pinned.preservesFittings(first.edit(0, Action.PIN).bay));
        CampusFacade held = wall(base.patch(30, pinned), facade.choice, new HashMap<>());
        CampusPanels sheet = panel(held, 1);
        CampusBench trial = new CampusBench(new CampusThreshold(sheet), 0, 1, null);
        assertEquals("benchPinned", trial.reason);
        assertNull(trial.apply(sheet.layout));
        assertFalse(sheet.layout.canEdit(base.patch(30, first.edit(0, Action.PIN).bay)));
        assertEquals(1, pinned.room(0).benches);
        assertFalse(CampusLayout.allowed(held.plan, held.page, SiteReservations.EMPTY, base.patch(30, first)));
        CampusFloors released = base.patch(30, north);
        assertTrue(CampusLayout.allowed(held.plan, held.page, SiteReservations.EMPTY, released));
        CampusLayout transientEdit = sheet.layout.expand(released);
        for (CampusLayout.Part part : transientEdit.parts) {
            if (!part.room() || part.bay == null || part.bay.id != 30 || part.slot != 0) continue;
            CampusBench blocked = new CampusBench(
                new CampusThreshold(new CampusPanels(transientEdit, part, 0)),
                0,
                1,
                null);
            assertEquals("benchRelease", blocked.reason);
            assertNull(blocked.proposal);
        }
        assertNull(first.benches(0, 4, 0).bay);
        assertNull(
            CampusRooms.layout(base, 3)
                .benches(0, 1, 0).bay);
    }

    @Test
    public void sideRoutesReachBothHalvesOfTheSameDoorAndReportBlockedSurveyCells() {
        for (int id : new int[] { 30, 31 }) {
            CampusFacade base = automatic(id);
            for (int side = 0; side < 2; side++) {
                CampusFacade full = aisle(base, new HashMap<>());
                CampusThreshold door = new CampusThreshold(panel(full, 1));
                CampusBench fit = new CampusBench(door, 1, side, null);
                assertFalse(fit.partial);
                assertNotNull(fit.proposal);
                for (int lane = 0; lane < 2; lane++) {
                    fit.lane = lane;
                    CampusWorkshopWalk walk = fit.path();
                    assertTrue(walk.reached());
                    assertEquals(side * 4, walk.bearing);
                    while (walk.index > 0) {
                        Pos old = walk.here().floor;
                        assertTrue(fit.move(walk.index - 1));
                        Pos now = walk.here().floor;
                        assertEquals(1, Math.abs(old.x - now.x) + Math.abs(old.z - now.z));
                        assertFalse(
                            walk.here()
                                .blocked());
                    }
                    assertEquals(door.floor(lane), walk.here().floor);
                }
                Pos at = fit.after[0].desk;
                Pos obstruction = new Pos(at.dimension, at.x, at.y + 2, at.z + (side == 0 ? -1 : 1));
                for (Cell cell : new Cell[] { Cell.BLOCK, Cell.UNKNOWN, Cell.PRIVATE, Cell.ACTIVE }) {
                    Map<Pos, Cell> world = new HashMap<>();
                    world.put(obstruction, cell);
                    CampusFacade changed = aisle(base, world);
                    if (cell != Cell.BLOCK) {
                        CampusLayout protectedArea = new CampusLayout(
                            changed.plan,
                            changed.plan.floors,
                            changed.page,
                            SiteReservations.EMPTY);
                        assertFalse(protectedArea.canEdit(fit.proposal));
                        assertFalse(protectedArea.clearSlot(changed.room.bay, changed.room.slot));
                        for (CampusLayout.Part part : protectedArea.parts)
                            assertFalse(part.room() && part.bay != null && part.bay.id == id && part.slot == 0);
                        continue;
                    }
                    CampusThreshold invalid = new CampusThreshold(panel(changed, 0));
                    CampusBench denied = new CampusBench(invalid, 0, side, null);
                    assertNotNull(denied.conflict);
                    assertNull(denied.proposal);
                    assertEquals(Issue.HEIGHT, denied.conflict.issue);
                }
            }
        }
    }

    @Test
    public void pairPreviewFitsBothWallsOrNeitherAndKeepsThePreviousPlan() {
        for (int id : new int[] { 30, 31 }) {
            CampusFacade empty = automatic(id);
            CampusPanels sheet = panel(aisle(empty, new HashMap<>()), 0);
            CampusBench both = new CampusBench(new CampusThreshold(sheet), 0, 0, null, sheet, true);
            assertNotNull(both.reason, both.apply(sheet.layout));
            assertTrue(both.both && !both.partial && both.after[0].reached() && both.after[1].reached());
            assertEquals(0, sheet.room.roomData().benches);
            assertEquals(
                3,
                both.proposal.rooms.find(id)
                    .room(0).benches);
            both.preview = false;
            assertNull(both.apply(sheet.layout));
            for (int side = 0; side < 2; side++) {
                Pos blocker = new Pos(
                    0,
                    empty.plan.west + empty.room.x + CampusBench.left(empty.room),
                    empty.room.y + 2,
                    empty.z + (side == 0 ? 2 : empty.room.depth - 3));
                Map<Pos, Cell> change = new HashMap<>();
                change.put(blocker, Cell.BLOCK);
                CampusPanels occupied = panel(aisle(empty, change), 0);
                CampusBench other = new CampusBench(new CampusThreshold(occupied), 0, 1 - side, null, occupied, true);
                assertNull(other.apply(occupied.layout));
                assertEquals("benchClash", other.reason);
                assertEquals(blocker.z, other.conflict.floor.z);
            }
        }
    }

    @Test
    public void hybridProposesOneNewDoorAndBenchAndCanUndoWithoutSaving() {
        CampusFloors levels = CampusFloors.EMPTY.edit(0, "Shop", 80, 6);
        CampusFacade base = wall(levels, WEST, new HashMap<>());
        CampusPanels sheet = panel(base, 0);
        CampusAvenue street = new CampusAvenue(sheet.layout);
        assertTrue(street.canFurnish());
        CampusPanels proposed = street.previewEntrance();
        assertNotNull(proposed);
        CampusPanels original = new CampusPanels(sheet.layout, street.current(), street.section);
        CampusBench fit = new CampusBench(new CampusThreshold(proposed), 0, 1, null, original);
        assertTrue(fit.newDoor);
        CampusFloors result = fit.apply(sheet.layout);
        assertNotNull(fit.reason, result);
        assertTrue(
            result.rooms.find(30)
                .room(0)
                .pinned());
        assertEquals(
            2,
            result.rooms.find(30)
                .room(0).benches);
        CampusLayout changed = sheet.layout.expand(result);
        assertTrue(changed.canEdit(sheet.layout.floors));
        assertFalse(new CampusAvenue(changed).canFurnish());
        assertNull(sheet.layout.floors.rooms.find(30));
        assertEquals(2, wall(result, WEST, new HashMap<>()).room.roomData().benches);
        CampusBench both = new CampusBench(new CampusThreshold(proposed), 0, 0, null, original, true);
        CampusFloors twin = both.apply(sheet.layout);
        assertNotNull(both.reason, twin);
        assertTrue(
            twin.rooms.find(30)
                .room(0)
                .pinned());
        assertEquals(3, wall(twin, WEST, new HashMap<>()).room.roomData().benches);
        assertTrue(
            sheet.layout.expand(twin)
                .canEdit(sheet.layout.floors));
        assertNull(sheet.layout.floors.rooms.find(30));
    }

    @Test
    public void sideWallPickUsesTheRenderedDepthAndIgnoresStaleFrames() {
        int[] pixels = new int[StreetLens.WIDTH * StreetLens.HEIGHT];
        float[] depth = new float[pixels.length];
        for (int id : new int[] { 30, 31 }) {
            CampusThreshold door = new CampusThreshold(panel(automatic(id), 0));
            for (int side = 0; side < 2; side++) {
                CampusBench bench = new CampusBench(door, 0, side, null);
                ThresholdScene scene = new ThresholdScene(door, bench.mask);
                scene.walk = bench.path();
                assertEquals(-1, scene.pickWall(98, 79));
                scene.revision(null);
                scene.paint(pixels, depth);
                assertEquals(side, scene.pickWall(98, 79));
                int[] after = pixels.clone();
                scene.walk.turn(4);
                assertEquals(-1, scene.pickWall(98, 79));
                scene = new ThresholdScene(door);
                scene.walk = bench.before[0];
                scene.revision(null);
                scene.paint(pixels, depth);
                assertEquals(side, scene.pickWall(98, 79));
                assertFalse(java.util.Arrays.equals(after, pixels));
            }
        }
    }

    @Test
    public void streetToBenchAndBackStopsGivingCreditAtTheSurveyEdge() {
        for (int id : new int[] { 30, 31 }) {
            CampusFacade wall = threshold(id, 5);
            CampusThreshold door = new CampusThreshold(panel(wall, 0));
            byte[] original = wall.plan.floors.encode();
            Bill bill = wall.review(SiteReservations.EMPTY, wall::snapshot);
            for (int lane = 0; lane < 2; lane++) {
                CampusWorkshopWalk walk = new CampusWorkshopWalk(door, lane, bill);
                assertTrue(walk.reached());
                assertEquals(3, walk.boundary);
                assertEquals(3, walk.attention());
                assertEquals(Issue.MARGIN, walk.path.get(3).issue);
                assertFalse(walk.move(-1));
                assertFalse(walk.move(walk.path.size()));
                Pos prev = null;
                for (int i = 0; i < walk.path.size(); i++) {
                    assertTrue(walk.move(i));
                    Pos pos = walk.here().floor;
                    assertTrue(pos.z < 0);
                    assertEquals(i < 3, walk.here().checked);
                    if (i < 3) assertEquals(door.floor(2 * i + lane), pos);
                    if (prev != null) assertEquals(1, Math.abs(pos.x - prev.x) + Math.abs(pos.z - prev.z));
                    prev = pos;
                }
                assertEquals(walk.desk, prev);
                assertEquals(walk.inward(), walk.bearing);
                for (int i = walk.index - 1; i >= 0; i--) assertTrue(walk.move(i));
                assertEquals((walk.inward() + 4) % 8, walk.bearing);
                assertEquals(door.floor(lane), walk.here().floor);
            }
            assertTrue(java.util.Arrays.equals(original, wall.plan.floors.encode()));
        }
    }

    @Test
    public void lowCeilingOrMissingFootingStopsOneLaneWithoutOpeningAnother() {
        for (int id : new int[] { 30, 31 }) {
            CampusFacade base = threshold(id, 5);
            CampusThreshold original = new CampusThreshold(panel(base, 0));
            for (int k = 0; k < 3; k++) {
                Pos first = original.floor(4);
                Pos hit = new Pos(0, first.x, first.y + k, first.z);
                Map<Pos, Cell> obstacles = new HashMap<>();
                obstacles.put(hit, k == 0 ? Cell.AIR : Cell.BLOCK);
                CampusFacade wall = aisle(base, obstacles);
                Bill bill = wall.review(SiteReservations.EMPTY, wall::snapshot);
                CampusThreshold door = new CampusThreshold(panel(wall, 0));
                CampusWorkshopWalk failed = new CampusWorkshopWalk(door, 0, bill);
                assertFalse(failed.reached());
                assertEquals(2, failed.attention());
                assertEquals(k == 0 ? Issue.SUPPORT : Issue.HEIGHT, failed.last().issue);
                assertEquals(k, failed.last().rise);
                assertEquals(first, failed.last().floor);
                CampusWorkshopWalk other = new CampusWorkshopWalk(door, 1, bill);
                assertTrue(other.reached());
                assertEquals(0, other.boundary);
                assertTrue(
                    other.path.stream()
                        .noneMatch(s -> s.floor.equals(first)));
                assertTrue(bill.missing.isEmpty());
            }
            for (Issue issue : new Issue[] { Issue.RESCAN, Issue.LOCK }) {
                CampusWorkshopWalk stale = new CampusWorkshopWalk(original, 0, new Bill().fail(issue, null));
                assertFalse(stale.reached());
                assertEquals(1, stale.path.size());
                assertEquals(issue, stale.last().issue);
            }
        }
    }

    @Test
    public void plannedLowLandingBlocksEvenACheckedDoor() {
        CampusFacade base = threshold(31, 5);
        CampusThreshold door = new CampusThreshold(panel(base, 0));
        Pos sill = door.floor(2);
        door.sheet.layout.parts.add(
            new CampusLayout.Part(
                CampusLayout.Kind.WALK,
                7,
                1,
                0,
                sill.x - base.plan.west,
                sill.z - base.plan.north,
                1,
                1,
                sill.y + 2,
                1));
        Bill bill = base.review(SiteReservations.EMPTY, base::snapshot);
        CampusWorkshopWalk low = new CampusWorkshopWalk(door, 0, bill);
        assertFalse(low.reached());
        assertEquals(1, low.boundary);
        assertEquals(sill, low.last().floor);
        assertEquals(Issue.HEIGHT, low.last().issue);
        assertTrue(new CampusWorkshopWalk(door, 1, bill).reached());
    }

    @Test
    public void resurveyRestoresPositionAndFindsDetourWithoutRestoringTheQuote() {
        CampusFacade base = threshold(30, 5);
        CampusThreshold door = new CampusThreshold(panel(base, 0));
        CampusWorkshopWalk walk = new CampusWorkshopWalk(door, 0, base.review(SiteReservations.EMPTY, base::snapshot));
        assertTrue(walk.move(walk.path.size() - 1));
        walk.turn(2);
        int section = door.sheet.panel(door.first);
        CampusPaneBookmark pin = new CampusPaneBookmark(new CampusPaneScope(base, section), 91, door.state(), walk);
        assertFalse(pin.fits(base.page));
        CampusFacade clear = aisle(base, new HashMap<>());
        assertNotNull(pin.resolve(base.plan, clear.page));
        CampusWorkshopWalk next = new CampusWorkshopWalk(new CampusThreshold(panel(clear, section)), 0, null);
        next.restore(pin.step, pin.bearing);
        assertEquals(walk.desk, next.here().floor);
        assertEquals(walk.bearing, next.bearing);
        assertEquals(0, next.boundary);
        assertEquals(Issue.CLEAR, next.here().issue);
        assertNull(next.bill);
        Map<Pos, Cell> obstacle = new HashMap<>();
        Pos spot = next.path.get(next.path.size() / 2).floor;
        obstacle.put(new Pos(0, spot.x, spot.y + 2, spot.z), Cell.BLOCK);
        CampusFacade changed = aisle(base, obstacle);
        CampusWorkshopWalk detour = new CampusWorkshopWalk(new CampusThreshold(panel(changed, section)), 0, null);
        assertTrue(detour.reached());
        assertTrue(
            detour.path.stream()
                .noneMatch(s -> s.floor.equals(spot)));
        obstacle.put(next.desk, Cell.AIR);
        CampusFacade blocked = aisle(base, obstacle);
        CampusWorkshopWalk stop = new CampusWorkshopWalk(new CampusThreshold(panel(blocked, section)), 0, null);
        stop.restore(pin.step, pin.bearing);
        assertFalse(stop.reached());
        assertEquals(Issue.SUPPORT, stop.here().issue);
        assertEquals(next.desk, stop.here().floor);
    }

    @Test
    public void entranceChecksBothLanesAndApproachesBeforeGrantingAnyCredit() {
        for (int id : new int[] { 30, 31 }) {
            CampusFacade wall = threshold(id, 5);
            CampusThreshold door = new CampusThreshold(panel(wall, 0));
            assertEquals(wall.door - 1, door.first);
            Bill verified = wall.review(SiteReservations.EMPTY, wall::snapshot);
            assertEquals(Issue.CLEAR, verified.issue);
            assertEquals(wall.x + (id == 30 ? 1 : -1), door.floor(0).x);
            assertEquals(wall.z + wall.door, door.floor(5).z);
            for (int n = 0; n < 6; n++) {
                Pos p = door.floor(n);
                assertTrue(p.z < 0);
                assertEquals(n, door.index(p));
                assertEquals('?', door.mark(n, null));
                assertEquals('+', door.mark(n, verified));
                for (int k = 0; k < 3; k++) {
                    Pos changed = new Pos(0, p.x, p.y + k, p.z);
                    assertEquals(n, door.index(changed));
                    int code = (k == 0 ? Cell.AIR : Cell.BLOCK).ordinal();
                    Bill stale = wall
                        .review(SiteReservations.EMPTY, at -> at.equals(changed) ? code : wall.snapshot(at));
                    assertEquals(Issue.RESCAN, stale.issue);
                    assertEquals('?', door.mark(n, stale));
                    Bill live = wall.inspect(at -> at.equals(changed) ? code : wall.snapshot(at), false);
                    assertEquals(k == 0 ? Issue.SUPPORT : Issue.HEIGHT, live.issue);
                    assertEquals(changed, live.problem);
                    for (int i = 0; i < 6; i++) assertEquals(i == n ? '!' : '?', door.mark(i, live));
                    assertEquals(0, live.done);
                    assertTrue(live.missing.isEmpty());
                }
                assertEquals(-1, door.index(new Pos(1, p.x, p.y, p.z)));
                assertEquals(-1, door.index(new Pos(0, p.x, p.y + 3, p.z)));
            }
        }
    }

    @Test
    public void eyeLevelPicksReverseWithoutSwappingTheSelectedWorldPosition() {
        int[] pixels = new int[StreetLens.WIDTH * StreetLens.HEIGHT];
        float[] depth = new float[pixels.length];
        for (int id : new int[] { 30, 31 }) {
            CampusFacade wall = threshold(id, 4);
            CampusThreshold door = new CampusThreshold(panel(wall, 0));
            ThresholdScene scene = new ThresholdScene(door);
            Pos pos = door.floor(door.site);
            assertEquals(-1, scene.pick(98, 79));
            for (boolean inside : new boolean[] { false, true }) {
                door.inside = inside;
                scene.paint(pixels, depth);
                int center = StreetLens.WIDTH / 4;
                int left = scene.pick(center - 4, 79);
                int right = scene.pick(center + 4, 79);
                assertEquals(door.sheet.room.depth + door.column(door.order(0)), left);
                assertEquals(door.sheet.room.depth + door.column(door.order(1)), right);
                assertEquals(pos, door.floor(door.site));
                assertEquals(-1, scene.pick(-1, 80));
                assertEquals(-1, scene.pick(center, StreetLens.HEIGHT / 2));
                int[] day = pixels.clone();
                door.dusk = true;
                scene.paint(pixels, depth);
                assertFalse(java.util.Arrays.equals(day, pixels));
                door.dusk = false;
                scene.paint(pixels, depth);
                assertTrue(java.util.Arrays.equals(day, pixels));
            }
        }
    }

    @Test
    public void rememberedDoorReopensOnlyItsSavedBandWithoutAResult() {
        CampusFacade wall = threshold(30, 12);
        CampusPanels sheet = panel(wall, 1);
        CampusThreshold door = new CampusThreshold(sheet);
        assertFalse(door.restore(-1));
        assertFalse(door.restore(6));
        assertFalse(door.restore(32));
        for (int i = 0; i < 6; i++) {
            door.site = i;
            door.inside = i % 2 == 0;
            door.dusk = i % 3 == 1;
            CampusPaneScope scope = new CampusPaneScope(wall, sheet.panel(door.column(i)));
            CampusPaneBookmark pin = new CampusPaneBookmark(scope, 45, door.state());
            CampusThreshold seen = new CampusThreshold(panel(pin.resolve(wall.plan, wall.page), pin.section));
            assertTrue(seen.restore(pin.doorway));
            assertEquals(door.floor(i), seen.floor(seen.site));
            assertEquals(door.inside, seen.inside);
            assertEquals(door.dusk, seen.dusk);
            assertEquals('?', seen.mark(seen.site, null));
        }
        for (int i = 0; i < 2; i++) {
            int j = door.light(i);
            assertEquals(Cell.GLOW, sheet.cell(j, 11, 0));
            CampusFacade high = sheet.course(wall.page, 2);
            assertEquals(Cell.GLOW, high.target(j, 91));
            assertEquals(Issue.SUPPORT, high.review(SiteReservations.EMPTY, high::snapshot).issue);
        }
    }

    @Test
    public void reopenFromPickedHeightAndRequireEveryMarginOfTheSavedCourse() {
        CampusFacade f = wall(pinned(12), WEST, new HashMap<>());
        CampusPanels p = panel(f, 1);
        assertEquals(0, p.phase());
        for (int rise = 1; rise < 12; rise++) {
            assertTrue(p.pick(p.left(p.order(5, f.room.depth)), p.top(rise)));
            assertEquals(rise, p.rise);
            CampusFacade selected = p.course(f.page, p.phase());
            assertTrue(selected.y <= 80 + rise && selected.y + selected.height > 80 + rise);
            assertEquals(f.room.number, selected.room.number);
            assertEquals(f.x, selected.x);
            assertEquals(f.z, selected.z);
            assertEquals(f.choice.material, selected.choice.material);
            assertNotNull(selected.frame);
        }
        assertNull(p.course(f.page, 3));
        assertTrue(p.select(0));
        assertEquals(0, p.phase());
        Survey local = Survey.capture(
            new Pos(0, f.x - 1, 80, f.z - 1),
            new Pos(0, f.x + 1, 85, f.z + f.room.depth),
            pos -> pos.y == 80 ? Cell.EARTH : Cell.AIR);
        CampusFacade front = p.course(local, 0);
        assertNotNull(front.frame);
        assertNull(p.course(local, 1).frame);
        assertEquals(Issue.CLEAR, front.review(SiteReservations.EMPTY, front::snapshot).issue);
        for (int i = 0; i < 6; i++) {
            Survey shortPage = Survey.capture(
                new Pos(0, f.x - 1 + (i == 0 ? 1 : 0), 80 + (i == 1 ? 1 : 0), f.z - 1 + (i == 2 ? 1 : 0)),
                new Pos(0, f.x + 1 - (i == 3 ? 1 : 0), 85 - (i == 4 ? 1 : 0), f.z + f.room.depth - (i == 5 ? 1 : 0)),
                pos -> Cell.AIR);
            CampusFacade noCredit = p.course(shortPage, 0);
            assertNull(noCredit.frame);
            assertEquals(
                Issue.MARGIN,
                noCredit.review(
                    SiteReservations.EMPTY,
                    pos -> { throw new AssertionError("Read outside the page"); }).issue);
        }
        p.mask = 1;
        assertNull(p.course(local, 0));
    }

    @Test
    public void approvedBandSeparatesGlassStoneAndLightsWithoutDuplicateCredit() {
        Map<Pos, Cell> world = new HashMap<>();
        CampusFacade f = wall(pinned(5), WEST, world);
        for (int i = 0; i < f.points.size(); i += 3) {
            Point p = f.points.get(i);
            world.put(p.pos, p.target);
        }
        CampusFacade saved = wall(pinned(5), WEST, world);
        Bill full = saved.review(SiteReservations.EMPTY, saved::snapshot);
        assertEquals(Issue.CLEAR, full.issue);
        int done = 0, glass = 0, lamps = 0, solids = 0;
        Map<Pos, Cell> union = new HashMap<>(world);
        for (int n = 0; n < 4; n++) {
            CampusPaneScope scope = new CampusPaneScope(saved, n);
            assertNull(scope.visible(null));
            assertFalse(scope.pending(null));
            Bill view = scope.visible(full);
            assertTrue(scope.pending(full));
            done += view.done;
            glass += view.glass;
            lamps += view.lamps;
            solids += view.solids();
            assertEquals(
                scope.amount(Cell.GLASS) + scope.amount(Cell.BRICK) + scope.amount(Cell.GLOW),
                view.done + view.missing.size());
            for (Point point : view.missing) {
                assertEquals(n, scope.index(point.pos));
                assertNull(union.put(point.pos, point.target));
            }
        }
        assertEquals(68, union.size());
        assertEquals(world.size(), done);
        assertEquals(full.glass, glass);
        assertEquals(full.lamps, lamps);
        assertEquals(full.solids(), solids);
        assertEquals(full.done, done);
    }

    @Test
    public void guideHoldsFinishedPanelThenSkipsItAndStopsAtHiddenDoor() {
        Map<Pos, Cell> world = new HashMap<>();
        CampusFacade f = wall(pinned(5), WEST, world);
        CampusPaneScope scope = new CampusPaneScope(f, 0);
        for (Point point : f.points) if (scope.index(point.pos) <= 1) world.put(point.pos, point.target);
        Bill live = f.inspect(
            p -> world.getOrDefault(p, p.y == 80 ? Cell.EARTH : Cell.AIR)
                .ordinal(),
            false);
        assertEquals(Issue.CLEAR, live.issue);
        assertFalse(scope.pending(live));
        assertTrue(scope.visible(live).missing.isEmpty());
        assertTrue(scope.visible(live).done > 0);
        scope.next(live);
        assertEquals(2, scope.section());
        scope.next(live);
        assertEquals(3, scope.section());
        scope.next(live);
        assertEquals(-1, scope.section());
        assertTrue(live == scope.visible(live));
        scope.next(live);
        assertEquals(2, scope.section());
        Pos door = new Pos(0, f.x + 1, f.y + 1, f.z + 8);
        assertTrue(scope.index(door) != scope.section());
        world.put(door, Cell.BLOCK);
        Bill hold = f.inspect(
            p -> world.getOrDefault(p, p.y == 80 ? Cell.EARTH : Cell.AIR)
                .ordinal(),
            false);
        assertEquals(Issue.HEIGHT, scope.visible(hold).issue);
        assertEquals(door, scope.visible(hold).problem);
        assertEquals(0, scope.visible(hold).done);
        assertFalse(scope.pending(hold));
        scope.next(hold);
        assertEquals(2, scope.section());
        for (Issue issue : new Issue[] { Issue.LOCK, Issue.RESCAN, Issue.SUPPORT }) {
            Bill denied = new Bill().fail(issue, null);
            assertFalse(scope.pending(denied));
            assertTrue(denied == scope.visible(denied));
        }
    }

    @Test
    public void bookmarkRestoresHeightAndSectionButNoCreditOnMissingMarginsOrNewRevision() {
        CampusFacade high = wall(pinned(12), new Choice(30, 0, 1, Finish.BRICK), new HashMap<>());
        CampusPaneBookmark pin = new CampusPaneBookmark(new CampusPaneScope(high, 2), 800);
        assertTrue(pin.active(2000));
        assertFalse(pin.active(2001));
        assertFalse(pin.active(799));
        assertFalse(pin.matches(high, 1));
        CampusFacade reopened = pin.resolve(high.plan, high.page);
        assertTrue(pin.matches(reopened, 2));
        assertEquals(86, reopened.y);
        assertFalse(high == reopened);
        assertEquals(Issue.SUPPORT, reopened.review(SiteReservations.EMPTY, reopened::snapshot).issue);
        Survey shortPage = Survey
            .capture(high.page.origin, new Pos(0, high.x + 1, 89, high.z + high.room.depth), p -> Cell.AIR);
        assertNull(pin.resolve(high.plan, shortPage));
        CampusPlan next = high.plan.attach(high.page, high.plan.name, high.plan.floors);
        assertNotNull(next);
        assertNull(pin.resolve(next, high.page));
        Pos other = new Pos(1, high.x, high.y, high.z);
        assertFalse(pin.fits(Survey.capture(other, other, p -> Cell.AIR)));
    }

    @Test
    public void savedDoorAndPaneCrossNegativeSeamAndEveryMissingBlockHasOnePlace() {
        Map<Pos, Cell> world = new HashMap<>();
        CampusFacade wall = wall(pinned(5), WEST, world);
        assertEquals(-52, wall.z);
        assertEquals(9, wall.door);
        assertFalse(
            wall.sector(-49)
                .equals(wall.sector(-48)));
        assertEquals(Cell.BRICK, wall.target(2, 81));
        assertEquals(Cell.GLASS, wall.target(6, 81));
        assertEquals(Cell.AIR, wall.target(8, 81));
        assertEquals(Cell.AIR, wall.target(9, 82));
        AtomicInteger samples = new AtomicInteger();
        Bill bill = wall.review(SiteReservations.EMPTY, pos -> {
            samples.incrementAndGet();
            return wall.snapshot(pos);
        });
        assertEquals(Issue.CLEAR, bill.issue);
        assertEquals(300, samples.get());
        assertEquals(68, bill.missing.size());
        assertEquals(2, bill.lamps);
        assertEquals(68, bill.solids() + bill.glass + bill.lamps);
        int previous = 80;
        for (Point point : bill.missing) {
            assertTrue(point.pos.y >= previous);
            previous = point.pos.y;
            assertNull(world.put(point.pos, point.target));
            Bill progress = wall.inspect(
                p -> world.getOrDefault(p, p.y == 80 ? Cell.EARTH : Cell.AIR)
                    .ordinal(),
                false);
            assertEquals(Issue.CLEAR, progress.issue);
            assertEquals(world.size(), progress.done);
            assertEquals(68 - world.size(), progress.missing.size());
        }
        CampusFacade built = wall(pinned(5), WEST, world);
        assertEquals(68, built.review(SiteReservations.EMPTY, built::snapshot).done);
        CampusFacade quartz = wall(pinned(5), new Choice(30, 0, 0, Finish.QUARTZ), world);
        assertEquals(Issue.FLOOR, quartz.review(SiteReservations.EMPTY, quartz::snapshot).issue);
    }

    @Test
    public void bothSidesOfThresholdBaseHiddenLaneAndChangedMarginStopTheGuide() {
        Map<Pos, Cell> world = new HashMap<>();
        CampusFacade f = wall(pinned(5), WEST, world);
        for (int dx = -1; dx <= 1; dx++) {
            Pos door = new Pos(0, f.x + dx, 82, f.z + 8);
            world.put(door, Cell.BLOCK);
            CampusFacade blocked = wall(pinned(5), WEST, world);
            assertEquals(Issue.HEIGHT, blocked.review(SiteReservations.EMPTY, blocked::snapshot).issue);
            assertEquals(Issue.RESCAN, f.review(SiteReservations.EMPTY, blocked::snapshot).issue);
            world.clear();
        }
        Pos margin = new Pos(0, f.x + 1, 82, f.z - 1);
        for (Cell cell : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED, Cell.ACTIVE, Cell.NETWORK }) {
            world.put(margin, cell);
            CampusFacade locked = wall(pinned(5), WEST, world);
            assertEquals(Issue.LOCK, locked.review(SiteReservations.EMPTY, locked::snapshot).issue);
            assertEquals(Issue.LOCK, f.inspect(locked::snapshot, false).issue);
        }
        world.clear();
        world.put(new Pos(0, f.x, 80, f.z), Cell.AIR);
        CampusFacade gap = wall(pinned(5), WEST, world);
        assertEquals(Issue.SUPPORT, gap.review(SiteReservations.EMPTY, gap::snapshot).issue);
        SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(f.page, 0, 0, 0, 1, 1), false);
        assertEquals(Issue.LOCK, f.review(sites, f::snapshot).issue);
        Survey shortPage = Survey.capture(f.page.origin, new Pos(0, f.x, 84, f.z + 1), p -> Cell.AIR);
        assertNull(CampusFacade.select(f.plan, shortPage, WEST).frame);
    }

    @Test
    public void higherBandNeedsMatchingCourseAndGeneratedOpeningsFollowTheirPreset() {
        Map<Pos, Cell> world = new HashMap<>();
        CampusFacade f = wall(pinned(10), WEST, world);
        Choice high = new Choice(30, 0, 1, Finish.BRICK);
        CampusFacade top = wall(pinned(10), high, world);
        assertEquals(Issue.SUPPORT, top.review(SiteReservations.EMPTY, top::snapshot).issue);
        for (Point point : f.points) world.put(point.pos, point.target);
        CampusFacade supported = wall(pinned(10), high, world);
        assertEquals(Issue.CLEAR, supported.review(SiteReservations.EMPTY, supported::snapshot).issue);
        assertEquals(72, supported.points.size());
        assertNull(CampusFacade.select(f.plan, f.page, new Choice(30, 0, 2, Finish.BRICK)));
        assertNull(CampusFacade.select(f.plan, f.page, new Choice(30, 3, 0, Finish.BRICK)));
        world.clear();
        for (CampusStyle style : CampusStyle.values()) for (int id = 30; id <= 31; id++) {
            CampusFloors floors = CampusFloors.EMPTY.edit(0, "Shop", 80, 7)
                .style(7, style);
            Bay bay = CampusRooms.layout(floors, id);
            for (int i = 0; i < bay.size(); i++) {
                CampusFacade front = wall(floors, new Choice(id, i, 0, Finish.QUARTZ), world);
                assertNotNull(front.frame);
                assertTrue(front.points.size() <= 100);
                assertEquals(Issue.CLEAR, front.review(SiteReservations.EMPTY, front::snapshot).issue);
                if (style != CampusStyle.HYBRID && bay.template.door(bay.room(i), i)
                    .alongX()) {
                    assertTrue(front.door > 0);
                    assertEquals(Cell.AIR, front.target(front.door - 1, 81));
                    assertEquals(Cell.AIR, front.target(front.door, 82));
                }
            }
        }
    }

    private static CampusFacade room(CampusFloors floors, Choice choice, Map<Pos, Cell> world) {
        CampusPlan start = CampusPlan.start(new Pos(0, -1, 80, -49));
        CampusLayout.Part room = CampusRooms.layout(floors, choice.bay)
            .part(floors, choice.slot, false);
        int x = start.west + room.x, z = start.north + room.z;
        Survey page = Survey.capture(
            new Pos(0, x - 1, 80, z - 1),
            new Pos(0, x + room.width, 87, z + room.depth),
            p -> world.getOrDefault(p, p.y == 80 ? Cell.EARTH : Cell.AIR));
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(start.store(data, start.attach(page, "Works", floors)));
        return CampusFacade.select(CampusPlan.read((NBTTagCompound) data.copy(), null), page, choice);
    }

    private static Choice trim(int side) {
        return new Choice(12, 0, side, Finish.QUARTZ, Section.TRIM);
    }

    @Test
    public void ledgeAcrossA4A5CountsCornersOnceAndKeepsTheEntryAndOutletClear() {
        CampusFloors floors = CampusFloors.EMPTY.edit(0, "Works", 80, 5)
            .style(3, CampusStyle.ATRIUM);
        Map<Pos, Cell> world = new HashMap<>();
        CampusFacade all = room(floors, trim(CampusTrim.ALL), world);
        assertNotNull(all.frame);
        assertEquals(16, all.points.size());
        int north = 0;
        for (Point p : all.points) {
            assertEquals(Cell.QUARTZ, p.target);
            assertEquals(81, p.pos.y);
            assertFalse(all.trim.threshold(p.pos.x - all.x, p.pos.z - all.z));
            assertFalse(p.pos.x == all.x + 4 && p.pos.z == all.z + 4);
            if (all.plan.sector(p.pos.x, p.pos.z) == 27) north++;
            else assertEquals(36, all.plan.sector(p.pos.x, p.pos.z));
        }
        assertEquals(10, north);
        int[] counts = { 6, 4, 2, 4 };
        for (int side = 0; side < 4; side++) {
            CampusFacade wall = room(floors, trim(side), world);
            assertEquals(counts[side], wall.points.size());
            Bill first = wall.review(SiteReservations.EMPTY, wall::snapshot);
            assertEquals(Issue.CLEAR, first.issue);
            for (Point p : first.missing) assertNull(world.put(p.pos, p.target));
        }
        CampusFacade done = room(floors, all.choice, world);
        Bill paid = done.review(SiteReservations.EMPTY, done::snapshot);
        assertEquals(16, paid.done);
        assertEquals(0, paid.solids());
        assertEquals(0, paid.glass + paid.lamps);
        assertNull(CampusFacade.select(all.plan, all.page, new Choice(12, 0, 0, Finish.BRICK, Section.TRIM)));
        assertNull(CampusFacade.select(all.plan, all.page, new Choice(16, 0, 0, Finish.QUARTZ, Section.TRIM)));
        assertNull(CampusFacade.select(all.plan, all.page, new Choice(256, 0, 0, Finish.QUARTZ, Section.TRIM)));
    }

    @Test
    public void savedLampsReplaceSolidsAndKeepTheirPositionsThroughTheNegativeSeam() {
        CampusFloors levels = CampusFloors.EMPTY.edit(0, "Works", 80, 5)
            .style(3, CampusStyle.ATRIUM);
        Bay original = CampusRooms.layout(levels, 12);
        Bay updated = original.trim(0, 5, false).bay;
        levels = levels.patch(12, updated);
        assertEquals(Finish.QUARTZ, CampusFacade.finish(updated, 0));
        Map<Pos, Cell> world = new HashMap<>();
        assertNull(room(levels, trim(CampusTrim.ALL), world));
        Choice all = new Choice(12, 0, CampusTrim.ALL, Finish.BRICK, Section.TRIM);
        CampusFacade whole = room(levels, all, world);
        Bill full = whole.review(SiteReservations.EMPTY, whole::snapshot);
        assertEquals(13, full.solids());
        assertEquals(3, full.lamps);
        for (int side = 0; side < 4; side++) {
            Choice choice = new Choice(12, 0, side, Finish.BRICK, Section.TRIM);
            CampusFacade wall = room(levels, choice, world);
            for (Point p : wall.points) assertNull(world.put(p.pos, p.target));
        }
        assertEquals(16, world.size());
        CampusFacade complete = room(levels, all, world);
        Bill done = complete.review(SiteReservations.EMPTY, complete::snapshot);
        assertEquals(16, done.done);
        assertEquals(0, done.lamps + done.solids());
        Choice east = new Choice(12, 0, CampusTrim.EAST, Finish.BRICK, Section.TRIM);
        CampusFacade face = room(levels, east, world);
        Pos lamp = face.points.get(1).pos;
        assertEquals(-65, lamp.z);
        assertEquals(Cell.GLOW, world.remove(lamp));
        assertEquals(Cell.BRICK, world.remove(face.points.get(2).pos));
        CampusFacade partial = room(levels, east, world);
        Bill remaining = partial.review(SiteReservations.EMPTY, partial::snapshot);
        assertEquals(2, remaining.done);
        assertEquals(1, remaining.lamps);
        assertEquals(1, remaining.solids());
        Bill lights = partial.trim.visible(remaining, CampusTrim.EAST, CampusTrim.Pass.LIGHTS);
        Bill blocks = partial.trim.visible(remaining, CampusTrim.EAST, CampusTrim.Pass.BLOCKS);
        assertEquals(0, lights.done + lights.solids() + blocks.lamps);
        assertEquals(1, lights.lamps);
        assertEquals(lamp, lights.missing.get(0).pos);
        assertEquals(2, blocks.done);
        assertEquals(1, blocks.solids());
        assertEquals(face.points.get(2).pos, blocks.missing.get(0).pos);
        assertEquals(2, remaining.missing.size());
        assertEquals(
            CampusTrim.Pass.ALL,
            CampusTrim.Pass.ALL.next()
                .next()
                .next());
        Pos last = face.points.get(3).pos;
        Bill stale = partial
            .review(SiteReservations.EMPTY, p -> p.equals(last) ? Cell.AIR.ordinal() : partial.snapshot(p));
        assertEquals(Issue.RESCAN, stale.issue);
        assertEquals(0, stale.lamps + stale.solids() + stale.done);
        for (CampusTrim.Pass pass : CampusTrim.Pass.values()) {
            assertEquals(stale, partial.trim.visible(stale, CampusTrim.EAST, pass));
        }
        world.put(lamp, Cell.BRICK);
        CampusFacade blocked = room(levels, east, world);
        Bill refused = blocked.review(SiteReservations.EMPTY, blocked::snapshot);
        assertEquals(Issue.FLOOR, refused.issue);
        assertEquals(0, refused.done + refused.lamps + refused.solids());
    }

    @Test
    public void independentLedgePreservesTheStreetWallAndEveryExistingGlazingBit() {
        CampusFloors base = CampusFloors.EMPTY.edit(0, "Works", 80, 6);
        Bay windows = CampusRooms.layout(base, 30)
            .window(0, 1).bay.edit(0, Action.INTERIOR).bay;
        Bay lit = windows.trim(0, 6, false).bay;
        assertTrue(
            windows.room(0)
                .withTrim(6)
                .same(lit.room(0)));
        CampusFloors before = base.patch(30, windows.edit(0, Action.PIN).bay);
        CampusFloors after = base.patch(30, lit.edit(0, Action.PIN).bay);
        Map<Pos, Cell> world = new HashMap<>();
        CampusFacade a = wall(before, WEST, world), b = wall(after, WEST, world);
        assertEquals(a.points.size(), b.points.size());
        for (int i = 0; i < a.points.size(); i++) {
            assertEquals(a.points.get(i).pos, b.points.get(i).pos);
            assertEquals(a.points.get(i).target, b.points.get(i).target);
        }
        Bill old = a.review(SiteReservations.EMPTY, a::snapshot);
        Bill now = b.review(SiteReservations.EMPTY, b::snapshot);
        assertEquals(Issue.CLEAR, now.issue);
        assertEquals(old.solids(), now.solids());
        assertEquals(old.glass, now.glass);
        assertEquals(old.lamps, now.lamps);
    }

    @Test
    public void changedBlockedOrUnseenLedgeNeverKeepsPartialCredit() {
        CampusFloors floors = CampusFloors.EMPTY.edit(0, "Works", 80, 5)
            .style(3, CampusStyle.ATRIUM);
        Map<Pos, Cell> world = new HashMap<>();
        Choice choice = trim(CampusTrim.EAST);
        CampusFacade f = room(floors, choice, world);
        Pos first = f.points.get(0).pos, last = f.points.get(3).pos;
        assertEquals(-66, first.z);
        assertEquals(-63, last.z);
        world.put(first, Cell.QUARTZ);
        CampusFacade one = room(floors, choice, world);
        Bill bill = one.review(SiteReservations.EMPTY, one::snapshot);
        assertEquals(1, bill.done);
        assertEquals(3, bill.solids());
        assertEquals(Issue.RESCAN, f.review(SiteReservations.EMPTY, one::snapshot).issue);
        for (Cell cell : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.CABLE, Cell.ACTIVE, Cell.NETWORK, Cell.BRICK }) {
            world.put(last, cell);
            CampusFacade bad = room(floors, choice, world);
            Bill blocked = bad.review(SiteReservations.EMPTY, bad::snapshot);
            assertEquals(cell == Cell.BRICK ? Issue.FLOOR : Issue.LOCK, blocked.issue);
            assertEquals(0, blocked.done + blocked.solids());
            assertEquals(0, one.inspect(bad::snapshot, false).done);
        }
        world.remove(last);
        Pos atDoor = new Pos(0, f.x + 4, 82, f.z + 8);
        world.put(atDoor, Cell.BLOCK);
        CampusFacade door = room(floors, choice, world);
        assertEquals(Issue.HEIGHT, door.review(SiteReservations.EMPTY, door::snapshot).issue);
        world.remove(atDoor);
        world.put(new Pos(0, last.x, 80, last.z), Cell.AIR);
        CampusFacade gap = room(floors, choice, world);
        assertEquals(Issue.SUPPORT, gap.review(SiteReservations.EMPTY, gap::snapshot).issue);
        SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(f.page, 0, 0, 0, 1, 1), false);
        assertEquals(Issue.LOCK, f.review(sites, f::snapshot).issue);
        Survey shortPage = Survey.capture(f.page.origin, new Pos(0, f.x + 8, 81, f.z + 8), p -> Cell.AIR);
        assertNull(CampusFacade.select(f.plan, shortPage, choice).frame);
    }

    private static CampusTrimPair pair(Map<Pos, Cell> changes) {
        CampusPlan start = CampusPlan.start(new Pos(0, 8, 80, 8));
        CampusFloors base = CampusFloors.EMPTY.edit(0, "Works", 80, 7)
            .style(3, CampusStyle.ATRIUM);
        Bay bay = CampusRooms.layout(base, 13)
            .trim(1, 6, false).bay.trim(0, 1, false).bay;
        CampusFloors floors = base.patch(13, bay);
        CampusLayout.Part a = bay.part(floors, 1, false), b = bay.part(floors, 0, false);
        CampusTrimPair.Bounds bounds = new CampusTrimPair.Bounds(
            new CampusTrimPair.Bounds(start, a),
            new CampusTrimPair.Bounds(start, b));
        assertTrue(bounds.fits());
        assertEquals(-36, bounds.x);
        assertEquals(4, bounds.south);
        Survey page = Survey.capture(
            new Pos(0, bounds.x, 80, bounds.z),
            new Pos(0, bounds.east, 82, bounds.south),
            p -> changes.getOrDefault(p, p.y == 80 ? Cell.EARTH : Cell.AIR));
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(start.store(data, start.attach(page, "Works", floors)));
        return CampusTrimPair
            .select(CampusPlan.read(data, null), page, CampusTrimPair.choice(a), CampusTrimPair.choice(b));
    }

    @Test
    public void oneLampIsCreditedOnceAcrossBothLedgesAndThreeSectors() {
        Map<Pos, Cell> changes = new HashMap<>();
        CampusTrimPair empty = pair(changes);
        assertEquals(48, empty.total);
        assertEquals(7, empty.lamps);
        Pos installed = empty.first.points.stream()
            .filter(p -> p.target == Cell.GLOW)
            .findFirst()
            .get().pos;
        changes.put(installed, Cell.GLOW);
        CampusTrimPair live = pair(changes);
        java.util.Set<Pos> reads = new java.util.HashSet<>();
        Bill quote = live.review(SiteReservations.EMPTY, p -> {
            assertTrue(reads.add(p));
            return live.first.snapshot(p);
        });
        assertTrue(reads.size() <= 1024);
        assertEquals(Issue.CLEAR, quote.issue);
        assertEquals(1, quote.done);
        assertEquals(47, quote.missing.size());
        assertEquals(6, quote.lamps);
        int[][] gaps = CampusPairLedger.missing(live, quote);
        assertEquals(2, gaps[29][Finish.QUARTZ.code]);
        assertEquals(23, gaps[30][Finish.QUARTZ.code]);
        assertEquals(12, gaps[30][Finish.BRICK.code]);
        assertEquals(4, gaps[39][Finish.BRICK.code]);
        assertEquals(31, gaps[0][4]);
        assertEquals(16, gaps[0][5]);
        for (int j = 0; j < 6; j++) assertEquals(gaps[0][j], gaps[29][j] + gaps[30][j] + gaps[39][j]);
        Bill lamps = CampusTrim.visible(quote, CampusTrim.Pass.LIGHTS, live.lamps, live.total);
        assertEquals(1, lamps.done);
        assertEquals(6, lamps.missing.size());
        assertEquals(41, CampusTrim.visible(quote, CampusTrim.Pass.BLOCKS, live.lamps, live.total).missing.size());
        for (Point point : quote.missing) assertNull(changes.put(point.pos, point.target));
        CampusTrimPair complete = pair(changes);
        assertEquals(48, complete.snapshot().done);
        assertTrue(complete.snapshot().missing.isEmpty());
    }

    private static CampusTrimPair litPair(Map<Pos, Cell> world) {
        Point lamp = pair(world).first.points.stream()
            .filter(p -> p.target == Cell.GLOW)
            .findFirst()
            .get();
        world.put(lamp.pos, lamp.target);
        return pair(world);
    }

    @Test
    public void checkedLocatorPicksOnlyOccupiedSectorsAcrossBothNegativeSeams() {
        CampusTrimPair pair = litPair(new HashMap<>());
        CampusTrimPair.Bounds box = new CampusTrimPair.Bounds(
            new CampusTrimPair.Bounds(pair.first.plan, pair.first.room),
            new CampusTrimPair.Bounds(pair.first.plan, pair.second.room));
        CampusLedgeMap map = new CampusLedgeMap(pair, box, pair.snapshot());
        assertEquals(3, map.tiles.size());
        assertEquals(47, map.missing.size());
        int x = map.column(-32), y = map.row(0);
        assertEquals(28, map.pick(x - 0.01, y - 0.01));
        assertEquals(29, map.pick(x, y - 0.01));
        assertEquals(38, map.pick(x, y));
        assertEquals(-1, map.pick(x - 0.01, y));
        assertEquals(-1, map.pick(map.column(box.east + 1), y));
        assertEquals(-1, map.pick(x, map.row(box.south + 1)));
        for (Point p : pair.snapshot().missing) {
            assertTrue(map.missing.contains(p.pos));
            assertEquals(pair.sector(p), map.pick(map.column(p.pos.x), map.row(p.pos.z)));
        }
    }

    @Test
    public void selectedSectorIsAnIntersectionWithMaterialAndRoom() {
        CampusTrimPair pair = litPair(new HashMap<>());
        Bill whole = pair.snapshot();
        assertTrue(CampusTrimScope.pending(pair, whole, 29));
        assertFalse(CampusTrimScope.pending(pair, whole, 0));
        assertFalse(CampusTrimScope.pending(pair, whole, -2));
        assertFalse(CampusTrimScope.pending(pair, whole, 81));
        CampusTrimScope scope = new CampusTrimScope(pair, 29);
        Bill east = scope.visible(whole, Pass.ALL);
        assertEquals(41, east.missing.size());
        assertEquals(1, east.done);
        assertEquals(6, east.lamps);
        for (Point p : east.missing) assertEquals(29, pair.sector(p));
        assertEquals(35, scope.visible(whole, Pass.BLOCKS).missing.size());
        scope.nextRoom(whole, Pass.ALL);
        assertEquals(pair.first.room, scope.room());
        assertEquals(29, scope.visible(whole, Pass.ALL).missing.size());
        assertEquals(1, scope.visible(whole, Pass.LIGHTS).done);
        assertEquals(6, scope.visible(whole, Pass.LIGHTS).lamps);
        assertTrue(scope.mixed());
        scope.nextRoom(whole, Pass.ALL);
        assertEquals(pair.second.room, scope.room());
        Bill bricks = scope.visible(whole, Pass.ALL);
        assertFalse(scope.mixed());
        assertEquals(0, bricks.done);
        assertEquals(12, bricks.missing.size());
        for (Point p : bricks.missing) assertEquals(Cell.BRICK, p.target);
        scope.nextRoom(whole, Pass.ALL);
        assertNull(scope.room());
        assertEquals(41, scope.visible(whole, Pass.ALL).missing.size());
        assertEquals(47, whole.missing.size());
        assertEquals(1, whole.done);
    }

    @Test
    public void completedSectorRecountsWithoutSwitchingAndSkipsFinishedWork() {
        Map<Pos, Cell> world = new HashMap<>();
        CampusTrimPair pair = litPair(world);
        Bill whole = pair.snapshot();
        CampusTrimScope scope = new CampusTrimScope(pair, -1);
        scope.nextSector(whole, Pass.ALL);
        assertEquals(28, scope.sector());
        Bill west = scope.visible(whole, Pass.ALL);
        assertEquals(2, west.missing.size());
        for (Point p : west.missing) world.put(p.pos, p.target);
        Bill updated = pair.inspect(null, pair(world).first::snapshot);
        assertEquals(45, updated.missing.size());
        assertEquals(3, updated.done);
        assertFalse(CampusTrimScope.pending(pair, updated, 28));
        assertEquals(28, scope.sector());
        assertEquals(2, scope.visible(updated, Pass.ALL).done);
        assertTrue(scope.visible(updated, Pass.ALL).missing.isEmpty());
        scope.nextSector(updated, Pass.ALL);
        assertEquals(29, scope.sector());
        scope.nextSector(updated, Pass.ALL);
        assertEquals(38, scope.sector());
        assertEquals(4, scope.visible(updated, Pass.ALL).missing.size());
        scope.nextSector(updated, Pass.ALL);
        assertEquals(-1, scope.sector());
        assertEquals(45, scope.visible(updated, Pass.ALL).missing.size());
        scope.nextSector(updated, Pass.ALL);
        assertEquals(29, scope.sector());
        scope.nextSector(updated, Pass.LIGHTS);
        assertEquals(-1, scope.sector());
        scope.nextRoom(updated, Pass.LIGHTS);
        assertEquals(pair.first.room, scope.room());
        scope.nextRoom(updated, Pass.LIGHTS);
        assertNull(scope.room());
    }

    @Test
    public void hiddenDoorOverridesAllThreeVisibilityFilters() {
        Map<Pos, Cell> world = new HashMap<>();
        CampusTrimPair pair = litPair(world);
        CampusTrimScope scope = new CampusTrimScope(pair, 29);
        scope.nextRoom(pair.snapshot(), Pass.LIGHTS);
        Pos door = new Pos(0, -20, 82, 3);
        assertEquals(38, pair.first.plan.sector(door.x, door.z));
        for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.BLOCK }) {
            world.put(door, cell);
            Bill full = pair.inspect(null, pair(world).first::snapshot);
            assertEquals(cell == Cell.BLOCK ? Issue.HEIGHT : Issue.LOCK, full.issue);
            scope.nextSector(full, Pass.LIGHTS);
            scope.nextRoom(full, Pass.LIGHTS);
            assertEquals(29, scope.sector());
            assertEquals(pair.first.room, scope.room());
            Bill shown = scope.visible(full, Pass.LIGHTS);
            assertEquals(full, shown);
            assertEquals(door, shown.problem);
            assertEquals(0, shown.done + shown.missing.size());
            assertFalse(CampusTrimScope.pending(pair, full, -1));
        }
    }

    @Test
    public void secondDoorAndReservationInvalidateTheEntirePair() {
        Map<Pos, Cell> world = new HashMap<>();
        Point point = pair(world).first.points.get(0);
        world.put(point.pos, point.target);
        CampusTrimPair original = pair(world);
        Pos door = new Pos(0, -20, 82, 3);
        for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.CABLE, Cell.ACTIVE, Cell.BLOCK }) {
            world.put(door, cell);
            CampusTrimPair blocked = pair(world);
            Bill quote = blocked.review(SiteReservations.EMPTY, blocked.first::snapshot);
            assertEquals(cell == Cell.BLOCK ? Issue.HEIGHT : Issue.LOCK, quote.issue);
            assertEquals(0, quote.done + quote.missing.size());
            assertNull(CampusPairLedger.missing(blocked, quote));
            assertEquals(Issue.RESCAN, original.review(SiteReservations.EMPTY, blocked.first::snapshot).issue);
            assertEquals(0, original.inspect(null, blocked.first::snapshot).done);
        }
        Survey page = original.first.page;
        SiteReservations sites = SiteReservations.EMPTY
            .with(PlatformDraft.local(page, door.x - page.origin.x, 0, door.z - page.origin.z, 1, 1), false);
        assertEquals(Issue.LOCK, original.review(sites, original.first::snapshot).issue);
        assertNull(
            CampusTrimPair.select(
                original.first.plan,
                Survey.capture(page.origin, door, p -> Cell.AIR),
                original.first.choice,
                original.second.choice));
        assertNull(CampusTrimPair.select(original.first.plan, page, original.first.choice, original.first.choice));
    }

    @Test
    public void largePairsOfferTwoIndividualScansWithoutExpandingTheServerBudget() {
        CampusPlan start = CampusPlan.start(new Pos(0, -1, 80, -1));
        CampusTrimPair.Bounds a = new CampusTrimPair.Bounds(
            start,
            new CampusLayout.Part(CampusLayout.Kind.HALL, 0, 0, 1, 2, 2, 14, 20, 80, 5));
        CampusTrimPair.Bounds b = new CampusTrimPair.Bounds(
            start,
            new CampusLayout.Part(CampusLayout.Kind.HALL, 0, 0, 2, 17, 2, 14, 20, 80, 5));
        assertTrue(a.fits() && b.fits());
        CampusTrimPair.Bounds both = new CampusTrimPair.Bounds(a, b);
        assertEquals(31, both.east - both.x + 1);
        assertTrue(both.reads > 1024);
        assertFalse(both.fits());
        CampusTrimPair.Bounds far = new CampusTrimPair.Bounds(
            start,
            new CampusLayout.Part(CampusLayout.Kind.HALL, 1, 0, 3, 60, 2, 6, 6, 80, 5));
        assertTrue(far.fits());
        assertFalse(new CampusTrimPair.Bounds(a, far).fits());
    }

    @Test
    public void pairWireBindsBothWholeCoursesAndRejectsPartialOrReorderedGuides() {
        Choice a = new Choice(268, 2, CampusTrim.ALL, Finish.BRICK, Section.TRIM);
        Choice b = new Choice(269, 1, CampusTrim.ALL, Finish.QUARTZ, Section.TRIM);
        Request quote = new Request(7, 1, null, null, a, b, false);
        PacketBuffer data = new PacketBuffer(Unpooled.buffer());
        quote.write(data);
        assertEquals(20, data.readableBytes());
        Request decoded = CampusDeckSync.decode(10, data);
        assertFalse(decoded.project);
        assertTrue(quote.matches(decoded));
        new Request(7, 2, null, null, a, b, true).write(data);
        Request guide = CampusDeckSync.decode(11, data);
        assertTrue(guide.project);
        assertTrue(guide.matches(decoded));
        assertFalse(guide.matches(new Request(8, 1, null, null, a, b, false)));
        assertFalse(guide.matches(new Request(7, 1, null, null, b, a, false)));
        assertFalse(guide.matches(new Request(7, 1, null, null, a, false)));
        assertFalse(new Request(7, 1, null, null, a, true).matches(quote));
        for (Choice invalid : new Choice[] { a, new Choice(12, 2, 4, Finish.BRICK, Section.TRIM),
            new Choice(269, 1, 1, Finish.BRICK, Section.TRIM), new Choice(269, 1, 4, Finish.QUARTZ, Section.FRONT) }) {
            data.clear();
            new Request(7, 1, null, null, a, invalid, true).write(data);
            assertNull(CampusDeckSync.decode(11, data));
        }
        data.clear();
        quote.write(data);
        assertNull(CampusDeckSync.decode(7, data));
        data.writeByte(0);
        assertNull(CampusDeckSync.decode(10, data));
        data.writerIndex(19);
        assertNull(CampusDeckSync.decode(11, data));
    }

    @Test
    public void ledgeWireBindsSideAndNinthBayBitWithoutIncreasingPacketSize() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        Choice high = new Choice(268, 3, CampusTrim.WEST, Finish.BRICK, Section.TRIM);
        Request quote = new Request(1, 1, null, null, high, false);
        new Request(1, 2, null, null, high, true).write(buf);
        assertEquals(16, buf.readableBytes());
        Request guide = CampusDeckSync.decode(8, buf);
        assertTrue(guide.matches(quote));
        assertFalse(
            guide.matches(new Request(1, 1, null, null, new Choice(12, 3, 3, Finish.BRICK, Section.TRIM), false)));
        assertFalse(
            guide.matches(new Request(1, 1, null, null, new Choice(268, 3, 2, Finish.BRICK, Section.TRIM), false)));
        for (int bad : new int[] { 5, 8, 15 }) {
            buf.clear();
            quote.write(buf);
            buf.setByte(14, Section.TRIM.code << 4 | bad);
            assertNull(CampusDeckSync.decode(7, buf));
        }
        buf.clear();
        quote.write(buf);
        buf.setByte(13, 8);
        assertNull(CampusDeckSync.decode(7, buf));
    }

    private static Choice choose(Section section) {
        return new Choice(30, 0, 0, Finish.BRICK, section);
    }

    private static Bill review(CampusFacade wall) {
        assertTrue(wall.shell.samples() <= 1024);
        return wall.review(SiteReservations.EMPTY, wall::snapshot);
    }

    @Test
    public void oneRoomAcrossZeroMatchesSeparateSectionsIncludingEveryCornerAndSkylight() {
        Map<Pos, Cell> world = new HashMap<>();
        CampusFloors floors = pinned(4);
        CampusFacade whole = room(floors, choose(Section.ROOM), world);
        assertEquals(-4, whole.z);
        assertEquals(456, review(whole).missing.size());
        assertEquals(Issue.ANCHOR, review(room(floors, choose(Section.ROOF), world)).issue);
        CampusFacade front = room(floors, WEST, world);
        for (Point p : front.points) assertNull(world.put(p.pos, p.target));
        CampusFacade perimeter = room(floors, choose(Section.WALLS), world);
        Bill walls = review(perimeter);
        assertEquals(50, walls.done);
        assertEquals(150, walls.missing.size());
        for (Point p : walls.missing) assertNull(world.put(p.pos, p.target));
        CampusFacade cap = room(floors, choose(Section.ROOF), world);
        Bill roof = review(cap);
        assertEquals(256, roof.missing.size());
        assertEquals(4, roof.lamps);
        assertTrue(roof.glass > 0 && roof.solids() > 0);
        for (Point p : roof.missing) assertNull(world.put(p.pos, p.target));
        assertEquals(456, world.size());
        CampusFacade loaded = room(floors, choose(Section.ROOM), world);
        assertEquals(456, review(loaded).done);
        assertEquals(Issue.RESCAN, whole.review(SiteReservations.EMPTY, loaded::snapshot).issue);
        world.clear();
        for (Point point : whole.points) {
            assertTrue(reachable(world, point.pos));
            assertNull(world.put(point.pos, point.target));
        }
        Point last = whole.points.get(whole.points.size() - 1);
        world.remove(last.pos);
        CampusFacade resumed = room(floors, choose(Section.ROOM), world);
        assertEquals(455, review(resumed).done);
        assertEquals(last.pos, review(resumed).missing.get(0).pos);
    }

    private static boolean reachable(Map<Pos, Cell> placed, Pos p) {
        if (p.y == 81 || placed.containsKey(new Pos(0, p.x, p.y - 1, p.z))) return true;
        for (int d : new int[] { -1, 1 })
            if (placed.containsKey(new Pos(0, p.x + d, p.y, p.z)) || placed.containsKey(new Pos(0, p.x, p.y, p.z + d)))
                return true;
        return false;
    }

    @Test
    public void cornerAndTransverseDoorsStayOpenForEveryBandAndPreset() {
        Map<Pos, Cell> world = new HashMap<>();
        for (int access : new int[] { 1, 10, 18, 21, 30, 39 }) {
            CampusFloors floors = CampusFloors.EMPTY.edit(0, "Shop", 80, 4)
                .patch(30, new Bay(30, false, new CampusRooms.Room(0, 0, 20, 19, 0, access)));
            CampusFacade shell = room(floors, choose(Section.ROOM), world);
            assertEquals(Issue.CLEAR, review(shell).issue);
            assertTrue(shell.shell.samples() <= 1020);
            for (Point p : shell.points) {
                assertTrue(reachable(world, p.pos));
                assertNull(world.put(p.pos, p.target));
            }
            int edge = access > 20 ? access - 20 : access;
            for (int i = edge - 1; i <= edge; i++)
                for (int y = 81; y <= 82; y++) for (int a = 0; a <= 1; a++) assertFalse(
                    world.containsKey(
                        new Pos(0, shell.minX() + (access > 20 ? i : 19 - a), y, shell.z + (access > 20 ? a : i))));
            world.clear();
        }
        for (CampusStyle style : CampusStyle.values()) for (int id = 30; id <= 31; id++) {
            CampusFloors floors = CampusFloors.EMPTY.edit(0, "Shop", 80, 6)
                .style(7, style);
            Bay layout = CampusRooms.layout(floors, id);
            for (int slot = 0; slot < layout.size(); slot++) {
                CampusFacade first = room(floors, new Choice(id, slot, 0, Finish.QUARTZ, Section.ROOM), world);
                if (style == CampusStyle.HYBRID) {
                    assertNull(first.frame);
                    continue;
                }
                for (int phase = 0; phase < first.phases; phase++) {
                    CampusFacade selected = room(
                        floors,
                        new Choice(id, slot, phase, Finish.QUARTZ, Section.ROOM),
                        world);
                    Bill bill = review(selected);
                    assertEquals(Issue.CLEAR, bill.issue);
                    for (Point p : bill.missing) {
                        assertTrue(reachable(world, p.pos));
                        assertNull(world.put(p.pos, p.target));
                    }
                }
                world.clear();
            }
        }
    }

    @Test
    public void staleRoofAndClosedMarginsNeverGivePartialCredit() {
        Map<Pos, Cell> world = new HashMap<>();
        CampusFloors floors = pinned(4);
        CampusFacade shell = room(floors, choose(Section.ROOM), world);
        Pos last = shell.points.get(shell.points.size() - 1).pos;
        world.put(last, Cell.BLOCK);
        CampusFacade blocked = room(floors, choose(Section.ROOM), world);
        Bill denied = review(blocked);
        assertEquals(last, denied.problem);
        assertTrue(denied.missing.isEmpty() && denied.done == 0);
        assertEquals(Issue.RESCAN, shell.review(SiteReservations.EMPTY, blocked::snapshot).issue);
        world.clear();
        for (Cell c : new Cell[] { Cell.ACTIVE, Cell.NETWORK, Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED }) {
            world.put(new Pos(0, shell.minX() - 1, 82, 0), c);
            assertEquals(Issue.LOCK, review(room(floors, choose(Section.ROOM), world)).issue);
        }
        world.clear();
        SiteReservations sites = SiteReservations.EMPTY.with(PlatformDraft.local(shell.page, 2, 0, 2, 1, 1), false);
        assertEquals(Issue.LOCK, shell.review(sites, shell::snapshot).issue);
        assertNull(wall(floors, choose(Section.ROOM), world).frame);
        assertNull(room(pinned(3), choose(Section.ROOM), world).frame);
        CampusFacade upper = room(pinned(7), new Choice(30, 0, 1, Finish.BRICK, Section.ROOM), world);
        assertEquals(Issue.SUPPORT, review(upper).issue);
        world.put(new Pos(0, shell.x + 1, 81, shell.z + shell.door), Cell.BLOCK);
        assertEquals(Issue.HEIGHT, review(room(floors, choose(Section.WALLS), world)).issue);
    }

    @Test
    public void reviewedWallCannotBeReplayedAsAnotherPartOfTheRoom() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        Request quote = new Request(12, 1, null, null, choose(Section.ROOM), false);
        for (Section section : Section.values()) {
            buf.clear();
            Choice part = section == Section.LOOKOUT ? new Choice(1, 0, 1, Finish.QUARTZ, section)
                : section == Section.GANTRY ? new Choice(267, 0, 0, Finish.BRICK, section)
                    : section == Section.BED || section == Section.TERRACE
                        || section == Section.GARDEN_STAIR
                        || section == Section.GARDEN_BRIDGE
                        || section == Section.GARDEN_LOOP ? new Choice(20, 0, 0, Finish.QUARTZ, section)
                            : choose(section);
            new Request(12, 2, null, null, part, true).write(buf);
            assertEquals(16, buf.readableBytes());
            Request decoded = CampusDeckSync.decode(8, buf);
            assertEquals(section, decoded.wall.section);
            assertEquals(section == Section.ROOM, decoded.matches(quote));
        }
        for (int bad : new int[] { 7, 27, 49, 64, Section.BED.code << 4, 255 }) {
            buf.clear();
            quote.write(buf);
            buf.setByte(14, bad);
            assertNull(CampusDeckSync.decode(7, buf));
        }
    }

    @Test
    public void onlyExactReviewedChoiceCanStartProjection() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        Request quote = new Request(12, 1, null, null, WEST, false);
        quote.write(buf);
        assertEquals(16, buf.readableBytes());
        Request guide = CampusDeckSync.decode(8, buf);
        assertTrue(guide.project && guide.matches(quote));
        assertFalse(guide.matches(new Request(13, 1, null, null, WEST, false)));
        assertFalse(guide.matches(new Request(12, 1, null, new CampusFlight.Choice(false, Finish.BRICK), false)));
        for (int i = 12; i <= 15; i++) {
            buf.clear();
            quote.write(buf);
            buf.setByte(i, buf.getUnsignedByte(i) ^ 1);
            assertFalse(guide.matches(CampusDeckSync.decode(7, buf)));
            buf.clear();
            quote.write(buf);
            buf.setByte(i, 255);
            assertNull(CampusDeckSync.decode(7, buf));
        }
        buf.clear();
        quote.write(buf);
        buf.writeByte(0);
        assertNull(CampusDeckSync.decode(8, buf));
        buf.writerIndex(15);
        assertNull(CampusDeckSync.decode(7, buf));
    }
}
