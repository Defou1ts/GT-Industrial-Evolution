package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;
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

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFork.Branch;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusPassageSync.Request;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusSpan.Pad;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusForkTest {

    static final CampusPlan START = CampusPlan.start(new Pos(0, -1, 80, -17));
    static final Pos GT = pos(76, 81, 88);
    static final int FACE = MachineFaces.encode(Cell.ACTIVE, SOUTH, WEST);
    private static final Survey PAGE = Survey.begin(pos(70, 80, 79), pos(77, 84, 88))
        .sample(p -> p.equals(GT) ? FACE : 0, 400);

    private static Pos pos(int x, int y, int z) {
        return new Pos(0, START.west + x, y, START.north + z);
    }

    static CampusJourney first(boolean both) {
        return first(both, 4);
    }

    static CampusJourney first(boolean both, int height) {
        CampusFloors levels = CampusFloors.EMPTY.edit(0, "Shop", 80, height)
            .edit(1, "Gallery", 80 + height, 4);
        CampusRooms.Bay left = CampusRooms.layout(levels, 30)
            .window(0, 1).bay.edit(0, Action.PIN).bay;
        if (!left.room(0)
            .alongX()) left = left.edit(0, Action.REROUTE).bay;
        levels = levels.patch(30, left);
        if (both) {
            CampusAvenue road = new CampusAvenue(new CampusLayout(START, levels, PAGE, SiteReservations.EMPTY));
            assertTrue(road.choose(31));
            levels = levels.patch(31, road.faceBoth().bay);
        }
        CampusPlan plan = START.attach(PAGE, "Mill", levels);
        return CampusJourney
            .select(CampusPassage.street(plan, PAGE, SiteReservations.EMPTY, 30, 0), 1, CampusJourney.NORTH);
    }

    @Test
    public void doorwayPageCanStartBothLegs() {
        CampusPlan plan = first(true).street.layout.plan;
        Survey doors = Survey.begin(pos(66, 80, 123), pos(77, 83, 142))
            .sample(
                p -> p.equals(pos(67, 81, 124)) ? Cell.BLOCK.ordinal()
                    : p.x <= START.west + 68 && p.y == 80 ? Cell.PAVING.ordinal() : 0,
                960);
        CampusJourney leg = CampusJourney
            .select(CampusPassage.street(plan, doors, SiteReservations.EMPTY, 30, 0), 1, CampusJourney.NORTH);
        assertNotNull(CampusFork.design(leg, 0, Finish.COBBLE, 5));
    }

    @Test
    public void unionOfTwoRealDoorsPaysOnceAndAgreesInEitherOrder() {
        CampusJourney one = first(true);
        for (int side = 0; side < 2; side++) for (Finish finish : Finish.values()) {
            CampusSpan span = CampusFork.design(one, side, finish, 5);
            assertNotNull(span);
            assertEquals(5, one.street.approach.room.number);
            assertEquals(8, span.pair.other.street.approach.room.number);
            CampusSpan a = CampusSpan.design(one, side, finish, true);
            CampusSpan b = CampusSpan.design(span.pair.other, side, finish, true);
            assertNull(CampusFork.combine(a, CampusSpan.design(span.pair.other, side, finish.next(), true)));
            Map<Pos, Cell> expected = new HashMap<>();
            for (CampusSpan part : new CampusSpan[] { a, b }) for (Pad pad : part.pads) {
                Cell old = expected.put(pad.pos, pad.target);
                if (old != null) assertSame(old, pad.target);
            }
            CampusSpan reverse = CampusFork.design(span.pair.other, side, finish, 0);
            assertEquals(expected.size(), reverse.pads.size());
            for (Pad pad : reverse.pads) assertSame(expected.get(pad.pos), pad.target);
            int shared = 0, landing = 0;
            for (int i = 0; i < span.pads.size(); i++) {
                Pad pad = span.pads.get(i);
                assertSame(expected.remove(pad.pos), pad.target);
                assertTrue(span.journeyAt(i).paths[side].contains(pad.step, pad.pos, true));
                if (pad.shared) landing++;
                if (span.pair.branch(i) == Branch.COMMON) shared++;
                for (boolean east : new boolean[] { true, false }) assertFalse(
                    CampusService.hatch(east, 80)
                        .meets(pad.pos.x - START.west, pad.pos.z - START.north, 1, 1));
            }
            assertTrue(expected.isEmpty());
            assertEquals(20, landing);
            assertTrue(shared >= landing);
            assertEquals(a.pads.size() + b.pads.size() - shared, span.pads.size());
            Set<Pos> reads = new HashSet<>();
            span.bill = span.inspect(p -> {
                assertTrue(reads.add(p));
                return p.equals(GT) ? FACE : 0;
            });
            assertEquals(State.CLEAR, span.bill.state);
            assertEquals(3 * span.pads.size() + 1, reads.size());
            assertTrue(reads.size() <= CampusJourney.LIMIT);
        }
    }

    @Test
    public void allSixOrdersPayEachColumnOnceAndStageAnyPairBeforeTheLanding() {
        CampusJourney j = first(true);
        CampusPlan plan = j.street.layout.plan;
        for (int side = 0; side < 2; side++) {
            CampusJourney[] entries = { j, CampusFork.design(j, side, Finish.BRICK, 4).pair.other,
                CampusFork.design(j, side, Finish.BRICK, 5).pair.other };
            Map<Pos, Cell> expected = new HashMap<>();
            Map<Pos, Integer> uses = new HashMap<>();
            for (CampusJourney entry : entries)
                for (Pad pad : CampusSpan.design(entry, side, Finish.BRICK, true).pads) {
                    Cell old = expected.put(pad.pos, pad.target);
                    if (old != null) assertSame(old, pad.target);
                    uses.merge(pad.pos, 1, Integer::sum);
                }
            for (int a = 0; a < 3; a++) for (int b = 0; b < 3; b++) {
                if (a == b) continue;
                CampusJourney start = entries[a], next = entries[b], last = entries[3 - a - b];
                int second = CampusFork.key(next.street.approach.room);
                int address = CampusFork.pack(second, CampusFork.key(last.street.approach.room));
                CampusSpan span = CampusFork.design(start, side, Finish.BRICK, address);
                assertEquals(address, span.pair.address());
                assertEquals(expected.size(), span.pads.size());
                Set<Pos> seen = new HashSet<>(), read = new HashSet<>();
                checkStage(span, Branch.FIRST_SECOND, start, next);
                checkStage(span, Branch.FIRST_THIRD, start, last);
                checkStage(span, Branch.SECOND_THIRD, next, last);
                span.bill = span.inspect(p -> {
                    assertTrue(read.add(p));
                    return p.equals(GT) ? FACE : 0;
                });
                assertEquals(State.CLEAR, span.bill.state);
                assertEquals(1 + expected.size() * 3, read.size());
                assertTrue(read.size() <= CampusJourney.LIMIT);
                int landing = 0;
                for (int i = 0; i < span.pads.size(); i++) {
                    Pad pad = span.pads.get(i);
                    assertTrue(seen.add(pad.pos));
                    assertSame(expected.get(pad.pos), pad.target);
                    assertEquals(uses.get(pad.pos) > 1, span.pair.branch(i) == Branch.COMMON);
                    assertTrue(span.journeyAt(i).paths[side].contains(pad.step, pad.pos, true));
                    for (boolean east : new boolean[] { true, false }) assertFalse(
                        CampusService.hatch(east, 80)
                            .meets(pad.pos.x - START.west, pad.pos.z - START.north, 1, 1));
                    if (pad.shared) landing++;
                }
                assertEquals(20, landing);
                CampusSpan gallery = CampusSpan.design(start, side, Finish.BRICK);
                CampusJoint joint = CampusJoint.design(gallery, true, true, address);
                if (joint == null) joint = CampusJoint.design(gallery, false, true, address);
                assertNotNull(joint);
                assertEquals(24, joint.seam);
                assertTrue(joint.separateStreet);
                assertEquals(Branch.BEFORE, joint.approach.branch);
                assertTrue(joint.checks.size() < CampusJourney.LIMIT);
                joint.report = joint.inspect(p -> p.equals(GT) ? FACE : 0);
                int at = joint.report.actions()
                    .nextSetBit(0);
                CampusJointPin hint = CampusJointPin.of(joint, at);
                NBTTagCompound owner = new NBTTagCompound();
                assertTrue(START.store(owner, plan));
                assertTrue(hint.remember(plan, owner));
                CampusJointPin pin = CampusJointPin.read(plan, owner);
                assertEquals(address, pin.partner);
                assertEquals(at, pin.index(CampusJoint.design(gallery, pin.whole, pin.through, pin.partner)));
                assertEquals(-1, pin.index(CampusJoint.design(gallery, joint.whole, true, second)));
            }
        }
    }

    @Test
    public void bothBuildingOrdersUseOneThresholdPaletteForAllDoorPermutations() {
        CampusJourney j = first(true);
        CampusJourney[] entries = { j, CampusFork.design(j, 0, Finish.COBBLE, 4).pair.other,
            CampusFork.design(j, 0, Finish.COBBLE, 5).pair.other };
        for (int side = 0; side < 2; side++) for (Finish finish : Finish.values()) {
            CampusSpan base = CampusFork.design(j, side, finish, CampusFork.pack(5, 4));
            Map<Pos, Cell> expected = new HashMap<>();
            Set<Pos> street = new HashSet<>(), crossing = new HashSet<>();
            for (Pad pad : base.pads) {
                street.add(pad.pos);
                expected.put(pad.pos, pad.target);
            }
            assertEquals(
                CampusFloorBill.Status.CLEAR,
                CampusCrossing.street(base)
                    .generate(j.street.layout, (p, c) -> {
                        if (c != Cell.AIR) {
                            crossing.add(p);
                            expected.put(p, c);
                        }
                    }));
            for (int a = 0; a < 3; a++) for (int b = 0; b < 3; b++) {
                if (a == b) continue;
                int address = CampusFork.CONNECTION | CampusFork.pack(
                    CampusFork.key(entries[b].street.approach.room),
                    CampusFork.key(entries[3 - a - b].street.approach.room));
                CampusSpan span = CampusFork.design(entries[a], side, finish, address);
                assertNotNull(span);
                assertEquals(address, span.pair.address());
                assertEquals(expected.size(), span.pads.size());
                int landing = 0;
                for (int i = 0; i < span.pads.size(); i++) {
                    Pad pad = span.pads.get(i);
                    assertSame(expected.get(pad.pos), pad.target);
                    assertSame(
                        !street.contains(pad.pos) ? Branch.LINK
                            : crossing.contains(pad.pos) ? Branch.OVERLAP : Branch.ROAD,
                        span.pair.branch(i));
                    if (pad.shared) landing++;
                    for (boolean east : new boolean[] { true, false }) assertFalse(
                        CampusService.hatch(east, 80)
                            .meets(pad.pos.x - START.west, pad.pos.z - START.north, 1, 1));
                }
                assertEquals(20, landing);
                for (boolean roadFirst : new boolean[] { true, false }) {
                    Map<Pos, Cell> paid = new HashMap<>();
                    for (Branch stage : roadFirst ? new Branch[] { Branch.STREET, Branch.LINK }
                        : new Branch[] { Branch.CROSSING, Branch.ROAD }) {
                        span.branch = stage;
                        for (int sector : span.sectors)
                            for (int i = 0; i < span.pads.size(); i++) if (span.includes(i, sector)) {
                                Pad pad = span.pads.get(i);
                                assertNull(paid.put(pad.pos, pad.target));
                            }
                        if (stage == Branch.STREET) assertEquals(street, paid.keySet());
                        if (stage == Branch.CROSSING) assertEquals(crossing, paid.keySet());
                    }
                    assertEquals(expected, paid);
                }
            }
        }
    }

    @Test
    public void eyeCanSeeEachCrossingGapFromAReviewedColumnWithoutChangingTheBill() {
        CampusJourney j = first(true);
        CampusSpan span = CampusFork.design(j, 0, Finish.COBBLE, CampusFork.CONNECTION | CampusFork.pack(5, 4));
        span.bill = span.inspect(p -> p.equals(GT) ? FACE : 0);
        ServiceScene scene = new ServiceScene(j.street);
        GalleryRenderer renderer = new GalleryRenderer(scene);
        int[] pixels = new int[GalleryRenderer.W * GalleryRenderer.H];
        Set<Pos> floor = new HashSet<>();
        for (Pad pad : span.pads) floor.add(pad.pos);
        span.branch = Branch.CROSSING;
        for (int i = 0; i < span.pads.size(); i++) if (span.includes(i, -1)) {
            scene.crossing(span, i);
            int generation = scene.generation;
            scene.crossing(span, i);
            assertEquals(generation, scene.generation);
            assertTrue(floor.contains(pos((int) scene.x, 80, (int) scene.z)));
            renderer.paint(pixels, scene.x, scene.z, scene.heading);
            boolean marker = false;
            for (int y = 48; y < 210; y++) for (int x = 0; x < GalleryRenderer.W; x++)
                if ((pixels[y * GalleryRenderer.W + x] & 0xffffff) == JointScene.PLACEMENT) marker = true;
            assertTrue("target visible at " + i, marker);
            assertTrue(span.bill.missing(i));
        }
    }

    @Test
    public void crossingGuideChecksTheRestOfTheStreetAndKeepsItsOwnAnchor() {
        CampusJourney j = first(true);
        int plain = CampusFork.pack(5, 4), address = plain | CampusFork.CONNECTION;
        CampusSpan span = CampusFork.design(j, 0, Finish.BRICK, address);
        assertNotNull(span);
        span.branch = Branch.OVERLAP;
        Set<Pos> reads = new HashSet<>();
        span.bill = span.inspect(p -> {
            assertTrue(reads.add(p));
            return p.equals(GT) ? FACE : 0;
        });
        assertEquals(State.CLEAR, span.bill.state);
        assertEquals(1 + 3 * span.pads.size(), reads.size());
        assertTrue(reads.size() <= CampusJourney.LIMIT);
        assertSame(CampusSpan.RESCAN, span.inspect(p -> 0));
        int threshold = span.next(-1, -1);
        Pos paid = span.pads.get(threshold).pos;
        span.bill = span.inspect(p -> p.equals(GT) ? FACE : p.equals(paid) ? Cell.GLASS.ordinal() : 0);
        assertFalse(span.bill.missing(threshold));
        span.branch = Branch.ROAD;
        Pos beam = span.pads.get(span.next(-1, -1))
            .at(2);
        span.branch = Branch.LINK;
        int at = span.next(-1, -1);
        assertTrue(at >= 0);
        int sector = span.pads.get(at).sector;
        CampusSpan.Guide guide = new CampusSpan.Guide(span, sector, at);
        assertTrue(guide.refresh(p -> p.equals(paid) ? Cell.GLASS : Cell.AIR));
        for (int i = 0; i < span.pads.size(); i++)
            assertEquals(span.pads.get(i).sector == sector && span.pair.branch(i) == Branch.LINK, guide.gaps.get(i));
        assertFalse(guide.refresh(p -> p.equals(paid) ? Cell.GLASS : p.equals(beam) ? Cell.BLOCK : Cell.AIR));
        CampusSpan.Bill old = span.bill;
        for (Pos stop : new Pos[] { beam, span.pads.get(at)
            .at(1), paid }) for (Cell c : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.BLOCK }) {
                span.bill = span.inspect(
                    p -> p.equals(GT) ? FACE
                        : p.equals(stop) ? c.ordinal() : p.equals(paid) ? Cell.GLASS.ordinal() : 0);
                assertEquals(c == Cell.BLOCK ? State.BLOCKED : State.GAP, span.bill.state);
                assertFalse(span.approved(old, sector));
            }
        for (int partner : new int[] { address, CampusFork.CONNECTION | 5 }) {
            CampusSpan gallery = CampusSpan.design(j, 0, Finish.BRICK);
            CampusJoint joint = CampusJoint.design(gallery, true, true, partner);
            if (joint == null) joint = CampusJoint.design(gallery, false, true, partner);
            assertNotNull(joint);
            assertEquals(24, joint.seam);
            assertTrue(joint.separateStreet);
            assertSame(Branch.BEFORE, joint.approach.branch);
            joint.report = joint.inspect(p -> p.equals(GT) ? FACE : 0);
            int point = joint.report.actions()
                .nextSetBit(0);
            CampusPlan plan = j.street.layout.plan;
            NBTTagCompound owner = new NBTTagCompound();
            assertTrue(START.store(owner, plan));
            assertTrue(
                CampusJointPin.of(joint, point)
                    .remember(plan, owner));
            CampusJointPin pin = CampusJointPin.read(plan, owner);
            assertEquals(partner, pin.partner);
            assertEquals(point, pin.index(CampusJoint.design(gallery, pin.whole, true, pin.partner)));
            assertEquals(-1, pin.index(CampusJoint.design(gallery, pin.whole, true, partner - CampusFork.CONNECTION)));
            Request prior = request(false, partner, 0, 0);
            for (Branch branch : Branch.values()) {
                Request show = request(true, partner, branch.ordinal(), 0);
                if (branch.ordinal() > Branch.STREET.ordinal()
                    || branch != Branch.ALL && branch != Branch.BEFORE && branch.ordinal() < Branch.LINK.ordinal())
                    assertNull(show);
                else {
                    assertTrue(show.matches(prior));
                    assertFalse(show.matches(request(false, partner - CampusFork.CONNECTION, 0, 0)));
                }
            }
        }
        for (int bad : new int[] { 129, 136, 191, 255, 256, 256 + plain, -1 }) assertFalse(CampusFork.valid(0, bad));
    }

    private static void checkStage(CampusSpan span, Branch stage, CampusJourney start, CampusJourney end) {
        int partner = CampusFork.key(end.street.approach.room);
        CampusSpan pair = CampusFork.design(start, span.side, span.finish, partner);
        Set<Pos> prefix = new HashSet<>();
        for (Pad pad : pair.pads) prefix.add(pad.pos);
        for (int i = 0; i < span.pads.size(); i++) {
            Pad pad = span.pads.get(i);
            span.branch = stage;
            assertEquals(prefix.contains(pad.pos) && !pad.shared, span.includes(i, pad.sector));
            span.branch = stage.deferred;
            assertEquals(!prefix.contains(pad.pos), span.includes(i, pad.sector));
        }
    }

    @Test
    public void hallSevenOnlyGuidesUnpaidExtensionAndStillChecksOtherHalls() {
        CampusSpan span = CampusFork.design(first(true), 0, Finish.COBBLE, CampusFork.pack(5, 4));
        span.branch = Branch.THIRD;
        Pad paid = span.pads.get(span.pair.secondEnd);
        span.bill = span.inspect(p -> p.equals(GT) ? FACE : p.equals(paid.pos) ? Cell.GLASS.ordinal() : 0);
        int sector = 8 * 9 + 4;
        int at = span.next(sector, -1);
        assertTrue(at >= 0);
        CampusSpan.Guide guide = new CampusSpan.Guide(span, sector, at);
        assertEquals(7, guide.third);
        assertFalse(guide.gaps.get(span.pair.secondEnd));
        assertTrue(guide.gaps.get(at));
        for (int i = guide.gaps.nextSetBit(0); i >= 0; i = guide.gaps.nextSetBit(i + 1)) {
            assertEquals(sector, span.pads.get(i).sector);
            assertEquals(Branch.THIRD, span.pair.branch(i));
        }
        Pad placed = span.pads.get(at);
        assertTrue(
            guide.refresh(p -> p.equals(paid.pos) ? Cell.GLASS : p.equals(placed.pos) ? placed.target : Cell.AIR));
        assertFalse(guide.gaps.get(at));
        Pos beam = span.pads.get(0)
            .at(2);
        assertFalse(
            guide.refresh(
                p -> p.equals(beam) ? Cell.BLOCK
                    : p.equals(paid.pos) ? Cell.GLASS : p.equals(placed.pos) ? placed.target : Cell.AIR));
        for (Cell c : new Cell[] { Cell.BLOCK, Cell.PRIVATE, Cell.UNKNOWN }) {
            CampusSpan.Bill old = span.bill;
            span.bill = span.inspect(p -> p.equals(GT) ? FACE : p.equals(beam) ? c.ordinal() : 0);
            assertEquals(c == Cell.BLOCK ? State.BLOCKED : State.GAP, span.bill.state);
            assertFalse(span.approved(old, sector));
        }
        assertSame(CampusSpan.RESCAN, span.inspect(p -> 0));
    }

    @Test
    public void orderedThirdDoorCannotBorrowAQuoteOrRepeatAnEntrance() {
        int key = CampusFork.pack(5, 4);
        Request prior = request(false, key, 0, 0);
        for (Branch b : Branch.values()) {
            Request show = request(true, key, b.ordinal(), 0);
            if (b.ordinal() > Branch.SECOND_THIRD.ordinal()) {
                assertNull(show);
                continue;
            }
            assertSame(b, show.branch);
            assertTrue(show.matches(prior));
            assertFalse(show.matches(request(false, 5, 0, 0)));
            assertFalse(show.matches(request(false, CampusFork.pack(4, 5), 0, 0)));
        }
        assertNull(request(true, key, Branch.values().length, 0));
        for (boolean on : new boolean[] { false, true }) {
            assertNull(request(on, key, 0, 1));
            assertNull(request(on, key, 0, -1));
            for (int bad : new int[] { 8, 63, 64, 64 + 5 * 8 + 5, CampusFork.pack(5, 0), CampusFork.pack(0, 4), 128,
                255 }) assertNull(request(on, bad, 0, 0));
        }
        assertNull(CampusFork.design(first(true), 0, Finish.BRICK, CampusFork.pack(5, 3)));
    }

    @Test
    public void deferredHallIsExcludedFromCostButStillRequiredForProjection() {
        CampusSpan span = CampusFork.design(first(true), 0, Finish.QUARTZ, CampusFork.pack(5, 4));
        for (Branch stage : Branch.values()) {
            if (stage.deferred == null) continue;
            span.branch = stage.deferred;
            span.bill = span.inspect(p -> p.equals(GT) ? FACE : 0);
            Pad deferred = span.pads.get(span.next(-1, -1));
            span.branch = stage;
            int start = span.next(-1, -1);
            CampusSpan.Guide guide = new CampusSpan.Guide(span, -1, start);
            assertTrue(guide.refresh(p -> Cell.AIR));
            for (int i = 0; i < span.pads.size(); i++)
                assertEquals(!span.pads.get(i).shared && span.pair.branch(i) != stage.deferred, guide.gaps.get(i));
            assertFalse(guide.refresh(p -> p.equals(deferred.at(2)) ? Cell.BLOCK : Cell.AIR));
            CampusSpan.Bill prior = span.bill;
            span.bill = span.inspect(p -> p.equals(GT) ? FACE : p.equals(deferred.pos) ? Cell.PAVING.ordinal() : 0);
            assertFalse(span.approved(prior, -1));
        }
    }

    @Test
    public void paidCommonBranchAndBothAdditionsPartitionEverySector() {
        CampusSpan span = CampusFork.design(first(true), 0, Finish.COBBLE, 5);
        Map<Pos, Cell> placed = new HashMap<>();
        for (int i = 0; i < span.pads.size(); i += 3) placed.put(span.pads.get(i).pos, Cell.GLASS);
        span.bill = span.inspect(
            p -> p.equals(GT) ? FACE
                : placed.getOrDefault(p, Cell.AIR)
                    .ordinal());
        assertEquals(State.CLEAR, span.bill.state);
        Set<Pos> paid = new HashSet<>(), todo = new HashSet<>();
        for (Branch branch : new Branch[] { Branch.SECOND, Branch.FIRST, Branch.COMMON }) {
            span.branch = branch;
            int gap = span.next(-1, -1);
            assertTrue(gap >= 0);
            for (int s : span.sectors) {
                for (int i = 0; i < span.pads.size(); i++) if (span.includes(i, s)) {
                    Pos p = span.pads.get(i).pos;
                    assertTrue((span.bill.missing(i) ? todo : paid).add(p));
                }
                int at = span.next(s, -1);
                assertEquals(at >= 0, span.approved(span.bill, s));
                if (at < 0) continue;
                CampusSpan.Guide guide = new CampusSpan.Guide(span, s, at);
                assertTrue(guide.refresh(p -> placed.getOrDefault(p, Cell.AIR)));
                for (int i = guide.gaps.nextSetBit(0); i >= 0; i = guide.gaps.nextSetBit(i + 1)) {
                    assertSame(branch, span.pair.branch(i));
                    assertEquals(s, span.pads.get(i).sector);
                }
            }
        }
        assertEquals(placed.keySet(), paid);
        assertEquals(span.pads.size(), paid.size() + todo.size());
    }

    @Test
    public void localGuideStillRejectsChangesInTheOtherWing() {
        CampusJourney one = first(true);
        CampusSpan span = CampusFork.design(one, 0, Finish.BRICK, 5);
        assertSame(CampusSpan.RESCAN, span.inspect(p -> 0));
        span.bill = span.inspect(p -> p.equals(GT) ? FACE : 0);
        span.branch = Branch.SECOND;
        int at = span.next(-1, -1);
        Pad pad = span.pads.get(at);
        Pad first = span.pads.get(0);
        CampusSpan.Guide guide = new CampusSpan.Guide(span, -1, at);
        assertEquals(span.pads.size() - span.pair.firstEnd, guide.gaps.cardinality());
        assertTrue(guide.refresh(p -> p.equals(pad.pos) ? pad.target : Cell.AIR));
        assertFalse(guide.gaps.get(at));
        assertFalse(guide.refresh(p -> p.equals(pad.pos) ? pad.target : p.equals(first.pos) ? first.target : Cell.AIR));
        assertFalse(guide.refresh(p -> p.equals(pad.pos) ? pad.target : p.equals(first.at(2)) ? Cell.BLOCK : Cell.AIR));
        for (Cell c : new Cell[] { Cell.UNKNOWN, Cell.BLOCK }) {
            CampusSpan.Bill fresh = span.inspect(p -> p.equals(GT) ? FACE : p.equals(pad.at(2)) ? c.ordinal() : 0);
            assertEquals(c == Cell.UNKNOWN ? State.GAP : State.BLOCKED, fresh.state);
            assertEquals(at, fresh.stop);
            assertFalse(fresh.same(span.bill));
        }
        assertNull(CampusFork.design(first(false), 0, Finish.BRICK, 5));
        assertNull(CampusFork.design(one, 0, Finish.BRICK, 0));
        assertNull(CampusFork.design(one, 0, Finish.BRICK, 8));
    }

    private static Request request(boolean show, int room, int branch, int extra) {
        PacketBuffer in = new PacketBuffer(Unpooled.buffer());
        try {
            in.writeByte(room);
            if (show) {
                in.writeByte(branch);
                in.writeByte(-1);
            }
            in.writeByte(0);
            in.writeLong(7);
            in.writeInt(show ? 2 : 1);
            in.writeInt(6);
            in.writeByte(30);
            in.writeByte(0);
            in.writeShort(1);
            in.writeByte(0);
            in.writeInt(show ? 1 : 0);
            if (extra < 0) in.writerIndex(in.writerIndex() - 1);
            if (extra > 0) in.writeByte(1);
            return CampusPassageSync.decode(show ? CampusPassageSync.SHOW_PAIR : CampusPassageSync.PAIR, in);
        } finally {
            in.release();
        }
    }

    @Test
    public void projectionMustNameTheSameSecondDoorAndAValidBranch() {
        Request prior = request(false, 5, 0, 0);
        Request show = request(true, 5, 1, 0);
        assertTrue(show.street && show.span && show.matches(prior));
        assertSame(Branch.SECOND, show.branch);
        assertFalse(show.matches(request(false, 4, 0, 0)));
        prior.partner = -1;
        assertFalse(show.matches(prior));
        assertSame(Branch.BEFORE, request(true, 5, 4, 0).branch);
        assertNull(request(true, 5, 5, 0));
        for (boolean on : new boolean[] { true, false }) {
            assertNull(request(on, 5, 1, -1));
            assertNull(request(on, 5, 1, 1));
            assertNull(request(on, 0, 1, 0));
            assertNull(request(on, 8, 1, 0));
        }
    }

    @Test
    public void twoDoorsShareOneFlightAndOneSavedReturnAddress() {
        CampusJourney j = first(true);
        CampusPlan plan = j.street.layout.plan;
        for (int side = 0; side < 2; side++) {
            CampusSpan gallery = CampusSpan.design(j, side, Finish.QUARTZ);
            CampusSpan street = CampusFork.design(j, side, Finish.QUARTZ, 5);
            CampusJoint joint = CampusJoint.design(gallery, true, true, 5);
            if (joint == null) joint = CampusJoint.design(gallery, false, true, 5);
            assertNotNull(joint);
            assertEquals(5, joint.partner);
            assertEquals(24, joint.seam);
            CampusJoint upper = CampusJoint.design(gallery, joint.whole);
            int lower = street.pads.size() - 20;
            assertEquals(upper.checks.size() + 3 * lower >= CampusJourney.LIMIT, joint.separateStreet);
            if (side == 0) assertTrue(joint.separateStreet);
            assertEquals(upper.checks.size() + (joint.separateStreet ? 0 : 3 * lower), joint.checks.size());
            Map<Pos, Cell> ground = new HashMap<>();
            for (CampusFlight.Point point : joint.flight.requirements())
                if (point.target != Cell.AIR) ground.put(point.pos, point.target == null ? Cell.EARTH : point.target);
            Set<Pos> reads = new HashSet<>();
            joint.report = joint.inspect(p -> {
                assertTrue(reads.add(p));
                return p.equals(GT) ? FACE
                    : ground.getOrDefault(p, Cell.AIR)
                        .ordinal();
            });
            assertTrue(reads.size() <= CampusJourney.LIMIT);
            assertTrue(joint.report.faults.isEmpty());
            Set<Pos> expected = new HashSet<>();
            for (CampusFlight.Point pt : upper.checks) expected.add(pt.pos);
            for (Pad pad : street.pads) for (int dy = 0; dy <= 2; dy++) expected.add(pad.at(dy));
            reads.remove(GT);
            if (joint.separateStreet) {
                CampusSpan before = joint.approach;
                assertEquals(Branch.BEFORE, before.branch);
                before.bill = before.inspect(p -> p.equals(GT) ? FACE : 0);
                CampusSpan.Guide lowerGuide = new CampusSpan.Guide(before, -1, before.next(-1, -1));
                assertEquals(lower, lowerGuide.gaps.cardinality());
                for (int i = 0; i < before.pads.size(); i++) if (lowerGuide.gaps.get(i)) {
                    Pad pad = before.pads.get(i);
                    assertFalse(pad.shared);
                    for (int dy = 0; dy <= 2; dy++) assertTrue(reads.add(pad.at(dy)));
                }
            }
            assertEquals(expected, reads);
            int at = joint.report.gaps.nextSetBit(0);
            assertTrue(at >= 0);
            CampusJointPin hint = CampusJointPin.of(joint, at);
            NBTTagCompound owner = new NBTTagCompound();
            assertTrue(START.store(owner, plan));
            assertTrue(hint.remember(plan, owner));
            CampusJointPin read = CampusJointPin.read(plan, owner);
            assertEquals(at, read.index(CampusJoint.design(gallery, read.whole, read.through, read.partner)));
            assertEquals(-1, read.index(upper));
            PacketBuffer out = new PacketBuffer(Unpooled.buffer());
            try {
                hint.write(out);
                assertEquals(44, out.readableBytes());
                int[] words = CampusJointPin.readWords(out);
                assertEquals(joint.whole ? 14 : 15, words[7]);
                assertEquals(
                    at,
                    CampusJointPin.decode(plan, words)
                        .index(joint));
                for (int bad : new int[] { 4, 5, 20, -1, Integer.MAX_VALUE }) {
                    words[7] = bad;
                    assertNull(CampusJointPin.decode(plan, words));
                }
            } finally {
                out.release();
            }
            CampusJoint.Guide guide = new CampusJoint.Guide(joint);
            assertTrue(guide.refresh(p -> ground.getOrDefault(p, Cell.AIR)));
            Pos beam = joint.checks.get(at).pos;
            ground.put(beam, Cell.BLOCK);
            assertFalse(guide.refresh(p -> ground.getOrDefault(p, Cell.AIR)));
            assertNull(joint.inspect(p -> p.equals(GT) ? FACE : p.equals(beam) ? Cell.PRIVATE.ordinal() : 0));
        }
    }

    @Test
    public void neighboringDoorsKeepBothApproachesOnTheSamePageWhenTheyFit() {
        CampusPlan plan = first(true).street.layout.plan;
        CampusJourney j = CampusJourney
            .select(CampusPassage.street(plan, PAGE, SiteReservations.EMPTY, 31, 0), 1, CampusJourney.GREENHOUSE);
        CampusSpan upper = CampusSpan.design(j, 1);
        CampusJoint merged = CampusJoint.design(upper, false, true, 5);
        assertNotNull(merged);
        assertFalse(merged.separateStreet);
        assertEquals(
            CampusJoint.design(upper, false).checks.size() + 3 * (merged.approach.pads.size() - 20),
            merged.checks.size());
        Set<Pos> checks = new HashSet<>();
        for (CampusFlight.Point point : merged.checks) assertTrue(checks.add(point.pos));
        for (Pad pad : merged.approach.pads) for (int y = 0; y <= 2; y++) assertTrue(checks.contains(pad.at(y)));
        Pos locked = merged.approach.pads.get(merged.approach.pair.firstEnd)
            .at(1);
        assertNull(merged.inspect(p -> p.equals(GT) ? FACE : p.equals(locked) ? Cell.PRIVATE.ordinal() : 0));
    }

    @Test
    public void pairedStairPacketsNeverAdoptAnUnrelatedApproval() {
        PacketBuffer in = new PacketBuffer(Unpooled.buffer());
        try {
            in.writeByte(5);
            in.writeShort(99);
            in.writeByte(8);
            in.writeLong(7);
            in.writeInt(2);
            in.writeInt(6);
            in.writeByte(30);
            in.writeByte(0);
            in.writeShort(1);
            in.writeByte(0);
            in.writeInt(0);
            Request resume = CampusPassageSync.decode(CampusPassageSync.RESUME_PAIR_ROUTE, in);
            assertTrue(resume.resume && resume.joint && resume.whole && resume.partner == 5 && resume.point == 99);
            in.setInt(25, 1);
            in.readerIndex(0);
            Request pin = CampusPassageSync.decode(CampusPassageSync.PIN_PAIR_ROUTE, in);
            assertEquals(99, pin.point);
            in.setByte(2, 5);
            in.setInt(12, 1);
            in.setInt(25, 0);
            in.readerIndex(2);
            Request quote = CampusPassageSync.decode(CampusPassageSync.PAIR_ROUTE, in);
            assertTrue(pin.matches(quote));
            assertFalse(pin.matches(request(false, 5, 0, 0)));
            in.setInt(12, 2);
            in.setInt(25, 1);
            in.readerIndex(2);
            assertTrue(
                CampusPassageSync.decode(CampusPassageSync.SHOW_PAIR_ROUTE, in)
                    .matches(quote));
            in.readerIndex(2);
            in.setByte(2, 0);
            assertNull(CampusPassageSync.decode(CampusPassageSync.SHOW_PAIR_ROUTE, in));
        } finally {
            in.release();
        }
    }
}
