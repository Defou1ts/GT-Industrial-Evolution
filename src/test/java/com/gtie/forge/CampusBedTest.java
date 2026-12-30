package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;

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
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusBedTest {

    private static final CampusPlan START = CampusPlan.start(new Pos(0, -97, 80, -161));

    private static CampusFloors floors() {
        return CampusFloors.EMPTY.edit(0, "Works", 80, 10);
    }

    private static CampusFacade greenhouse(int id, int side) {
        CampusFloors original = floors();
        Bay bay = CampusRooms.layout(original, id)
            .bed(0, side).bay;
        assertNotNull(bay);
        CampusFloors levels = original.patch(id, bay);
        Part room = bay.part(levels, 0, false);
        CampusBed bed = new CampusBed(room);
        int x = START.west + room.x, z = START.north + room.z;
        Survey page = Survey.capture(
            new Pos(0, x + bed.west, 80, z - 1),
            new Pos(0, x + bed.east, 83, z + room.depth),
            p -> p.y == 80 ? Cell.EARTH : Cell.AIR);
        assertTrue(CampusLayout.allowed(START, page, SiteReservations.EMPTY, levels));
        NBTTagCompound owner = new NBTTagCompound();
        assertTrue(START.store(owner, START.attach(page, "East", levels)));
        CampusPlan saved = CampusPlan.read((NBTTagCompound) owner.copy(), null);
        Choice choice = new Choice(id, 0, side - 1, bed.material, Section.BED);
        return CampusFacade.select(saved, page, choice);
    }

    @Test
    public void raisesOnlyTheSelectedSetbackWithinTheExistingStorey() {
        CampusFloors base = CampusFloors.EMPTY.edit(0, "Works", 199, 4)
            .edit(1, "Gallery", 203, 5)
            .style(5, CampusStyle.ATRIUM);
        Bay bay = CampusRooms.layout(base, 20);
        assertEquals(2, bay.part(base, 0, false).height);
        Bay proposal = bay.bed(0, 1, true).bay;
        assertNotNull(proposal);
        CampusFloors next = base.patch(20, proposal);
        CampusFloors saved = CampusFloors.decode(next.encode());
        Bay loaded = saved.rooms.find(20);
        assertEquals(4, loaded.part(saved, 0, false).height);
        assertEquals(2, loaded.part(saved, 1, false).height);
        assertTrue(
            bay.room(1)
                .same(loaded.room(1)));
        assertTrue(loaded.room(0).tall);
        assertEquals(1, loaded.room(0).bed);
        assertTrue(CampusBed.central(loaded.entrance(0)));
        assertTrue(CampusBed.central(loaded.edit(0, Action.PIN).bay.entrance(0)));
        assertEquals(203, saved.get(1).y);
    }

    @Test
    public void eastDraftKeepsSiblingAndRejectsLockedAndPartialChanges() {
        CampusFloors base = floors();
        for (int id : new int[] { 20, 21 }) for (int side = 1; side <= 2; side++) {
            CampusFacade wall = greenhouse(id, side);
            Bay changed = wall.room.bay;
            assertTrue(CampusBed.central(changed.entrance(0)));
            assertTrue(
                changed.room(0)
                    .glass()
                    && changed.room(0)
                        .planted());
            assertEquals(side, changed.room(0).bed);
            if (id == 20) assertTrue(
                CampusRooms.layout(base, id)
                    .room(1)
                    .same(changed.room(1)));
            assertEquals("pinned", changed.bed(0, 0).error);
            Bay loose = changed.edit(0, Action.PIN).bay;
            assertNotNull(loose);
            CampusFloors released = wall.plan.floors.patch(id, loose);
            assertTrue(CampusLayout.allowed(wall.plan, wall.page, SiteReservations.EMPTY, released));
            CampusFloors moved = released.patch(id, loose.bed(0, 3 - side).bay);
            assertFalse(CampusLayout.allowed(wall.plan, wall.page, SiteReservations.EMPTY, moved));
            CampusPlan second = wall.plan.attach(wall.page, "East", released);
            assertTrue(CampusLayout.allowed(second, wall.page, SiteReservations.EMPTY, moved));
            assertTrue(
                CampusLayout
                    .allowed(second, wall.page, SiteReservations.EMPTY, released.patch(id, loose.bed(0, 0).bay)));
            assertNull(CampusFacade.select(second, wall.page, wall.choice));
            byte[] data = wall.plan.floors.encode();
            assertArrayEquals(
                data,
                CampusFloors.decode(data)
                    .encode());
            CampusFloors plain = released.patch(id, loose.bed(0, 0).bay.edit(0, Action.PIN).bay);
            byte[] legacy = plain.encode();
            assertArrayEquals(
                legacy,
                CampusFloors.decode(legacy)
                    .encode());
            assertEquals(legacy.length, data.length);
            int differences = 0;
            for (int n = 0; n < data.length; n++) if (legacy[n] != data[n]) {
                byte[] partial = data.clone();
                partial[n] = legacy[n];
                assertNull(CampusFloors.decode(partial));
                differences++;
            }
            assertEquals(2, differences);
        }
    }

    @Test
    public void terraceAndAtriumDoorsReleaseWithoutCuttingThroughTheBed() {
        for (CampusStyle style : new CampusStyle[] { CampusStyle.ATRIUM, CampusStyle.TERRACES }) {
            CampusFloors levels = floors().style(5, style);
            Bay old = CampusRooms.layout(levels, 20);
            Bay bay = old.bed(0, 1).bay;
            assertNotNull(levels.patch(20, bay));
            assertTrue(
                bay.room(1)
                    .same(old.room(1)));
            Bay loose = bay.edit(0, Action.PIN).bay;
            assertNotNull(levels.patch(20, loose));
            assertTrue(CampusBed.central(loose.entrance(0)));
            assertFalse(
                loose.room(0)
                    .pinned());
            Bay moved = loose.bed(0, 2).bay;
            assertNotNull(levels.patch(20, moved));
            assertTrue(
                moved.room(0)
                    .pinned());
            assertNotNull(levels.patch(20, loose.bed(0, 0).bay));
            assertNull(
                levels.patch(20, bay)
                    .edit(1, "Low", 82, 4));
        }
    }

    @Test
    public void exactBedRequestCannotSubstituteAnotherSideOrParcel() {
        CampusFacade bed = greenhouse(20, 1);
        for (int id : new int[] { 19, 24, 30, 31, 56 })
            assertFalse(new Choice(id, 0, 0, bed.choice.material, Section.BED).valid());
        assertNull(CampusFacade.select(bed.plan, bed.page, new Choice(20, 0, 1, bed.choice.material, Section.BED)));
        assertNull(
            CampusFacade.select(bed.plan, bed.page, new Choice(20, 0, 0, bed.choice.material.next(), Section.BED)));
        assertNull(CampusFacade.select(bed.plan, bed.page, new Choice(20, 1, 0, bed.choice.material, Section.BED)));
        Request check = new Request(15, 1, null, null, bed.choice, false);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            check.write(buf);
            assertEquals(16, buf.readableBytes());
            Request guide = CampusDeckSync.decode(8, buf);
            assertTrue(guide.project && guide.matches(check));
            buf.readerIndex(0);
            buf.setByte(14, Section.BED.code << 4 | 2);
            assertNull(CampusDeckSync.decode(8, buf));
        } finally {
            buf.release();
        }
        Survey partial = Survey.capture(bed.page.origin, bed.page.origin, p -> Cell.EARTH);
        assertNull(CampusFacade.select(bed.plan, partial, bed.choice).frame);
        CampusPaneBookmark mark = new CampusPaneBookmark(bed, 100);
        assertTrue(mark.active(1300));
        assertFalse(mark.active(1301));
        assertNull(mark.resolve(bed.plan, partial));
        assertNull(mark.resolve(bed.plan.attach(bed.page, "East"), bed.page));
        assertNotNull(mark.resolve(bed.plan, bed.page));
    }

    @Test
    public void bothSidesHaveAnIndependentBillAndAContinuousProtectedApproach() {
        for (int id : new int[] { 20, 21 }) for (int side = 1; side <= 2; side++) {
            CampusFacade wall = greenhouse(id, side);
            Map<Pos, Integer> reads = new HashMap<>();
            Bill bill = wall.review(SiteReservations.EMPTY, p -> {
                assertNull(reads.put(p, 1));
                return wall.snapshot(p);
            });
            assertEquals(Issue.CLEAR, bill.issue);
            assertTrue(reads.size() <= 336);
            assertEquals(12, bill.missing.size());
            assertEquals(2, bill.lamps);
            assertEquals(4, bill.glass);
            assertEquals(
                4,
                bill.missing.stream()
                    .filter(p -> p.target == Cell.HEDGE)
                    .count());
            Point installed = wall.points.get(0);
            Bill partial = wall
                .inspect(p -> p.equals(installed.pos) ? installed.target.ordinal() : wall.snapshot(p), false);
            assertEquals(wall.points.get(1), wall.bed.selected(wall, partial, false));
            assertEquals(wall.points.get(2), wall.bed.selected(wall, partial, true));
            assertEquals(
                wall.points.get(2),
                wall.inspect(
                    p -> p.equals(installed.pos) ? installed.target.ordinal() : wall.snapshot(p),
                    false).missing.get(0));
            assertEquals(1, partial.done);
            CampusTrim trim = new CampusTrim(wall.room);
            Map<Pos, Integer> built = new HashMap<>();
            for (Point point : wall.points) {
                assertEquals(-1, trim.side(point.pos.x - wall.x, point.pos.z - wall.z));
                assertFalse(wall.bed.aisle(point.pos.x - wall.x, point.pos.z - wall.z));
                assertNull(built.put(point.pos, point.target.ordinal()));
                Bill next = wall.inspect(p -> built.getOrDefault(p, wall.snapshot(p)), false);
                assertEquals(built.size(), next.done);
                assertEquals(12 - next.done, next.missing.size());
            }
            assertEquals(
                Issue.LOCK,
                wall.review(
                    SiteReservations.EMPTY.with(wall.frame, false),
                    p -> { throw new AssertionError(); }).issue);
            for (int lane = 0; lane <= 1; lane++) {
                Pos block = new Pos(0, id == 20 ? wall.maxX() : wall.minX(), 82, wall.z + wall.room.depth / 2 - lane);
                assertTrue(reads.containsKey(block));
                assertEquals(
                    Issue.RESCAN,
                    wall.review(
                        SiteReservations.EMPTY,
                        p -> p.equals(block) ? Cell.BLOCK.ordinal() : wall.snapshot(p)).issue);
                Bill blocked = wall.inspect(
                    p -> p.equals(block) ? Cell.BLOCK.ordinal() : built.getOrDefault(p, wall.snapshot(p)),
                    false);
                assertEquals(Issue.HEIGHT, blocked.issue);
                assertEquals(0, blocked.done);
                assertTrue(blocked.missing.isEmpty());
            }
            for (Pos pos : reads.keySet()) {
                Bill hidden = wall.inspect(p -> p.equals(pos) ? Cell.PRIVATE.ordinal() : wall.snapshot(p), false);
                assertEquals(Issue.LOCK, hidden.issue);
                assertTrue(hidden.missing.isEmpty());
            }
        }
    }
}
