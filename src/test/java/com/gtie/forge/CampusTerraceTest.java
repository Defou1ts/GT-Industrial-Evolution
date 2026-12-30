package com.gtie.forge;

import static org.junit.Assert.*;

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

public final class CampusTerraceTest {

    // The main landing straddles the Z=0 seam. All targets have negative X.
    private static final CampusPlan START = CampusPlan.start(new Pos(0, -65, 199, 0));

    private static CampusFloors original() {
        return CampusFloors.EMPTY.edit(0, "Works", 199, 4)
            .edit(1, "Gallery", 203, 5)
            .style(5, CampusStyle.ATRIUM);
    }

    private static CampusFacade terrace(int side) {
        CampusFloors base = original();
        Bay old = CampusRooms.layout(base, 20);
        Bay bay = old.terrace(0, 1, side, true).bay;
        assertNotNull(bay);
        CampusFloors levels = base.patch(20, bay);
        assertNotNull(levels);
        Part room = bay.part(levels, 0, false);
        CampusBed bed = new CampusBed(room);
        int x = START.west + room.x, z = START.north + room.z;
        assertEquals(-4, z);
        Survey page = Survey.capture(
            new Pos(0, x + bed.west, 199, z - 1),
            new Pos(0, x + bed.east, 202, z + room.depth),
            p -> p.y == 199 ? Cell.EARTH : Cell.AIR);
        assertTrue(CampusLayout.allowed(START, page, SiteReservations.EMPTY, levels));
        NBTTagCompound nbt = new NBTTagCompound();
        assertTrue(START.store(nbt, START.attach(page, "East", levels)));
        CampusPlan saved = CampusPlan.read((NBTTagCompound) nbt.copy(), null);
        assertArrayEquals(levels.encode(), saved.floors.encode());
        return CampusFacade.select(saved, page, new Choice(20, 0, side - 1, bed.material, Section.TERRACE));
    }

    @Test
    public void hybridSetsBackOnlyAnUnfittedRoomAndKeepsTheDoorOpen() {
        CampusFloors base = CampusFloors.EMPTY.edit(0, "Works", 199, 6);
        for (int id = 20; id <= 23; id++) {
            Bay old = CampusRooms.layout(base, id);
            Bay next = old.terrace(0, 2, 1, true).bay;
            if (id == 23) {
                // Width eight is already minimal, and the next shed starts two blocks behind it.
                assertNull(next);
                assertEquals("terraceSpace", old.terrace(0, 2, 1, true).error);
                assertTrue(old.same(CampusRooms.generated(base, id)));
                continue;
            }
            assertNotNull(next);
            assertNotNull(base.patch(id, next));
            assertEquals(
                4,
                next.room(0)
                    .landing(next.q).w);
            assertTrue(
                next.room(0)
                    .landing(next.q)
                    .fits());
            assertTrue(next.room(0).w >= 8);
            assertTrue(CampusBed.central(next.entrance(0)));
            assertEquals(2, next.room(0).bed);
            for (int i = 1; i < old.size(); i++) assertTrue(
                old.room(i)
                    .same(next.room(i)));
            if (next.room(0).w < old.room(0).w) {
                Bay existing = old.bed(0, 2, true).bay.edit(0, Action.PIN).bay;
                assertEquals("terraceSpace", existing.terrace(0, 2, 1, true).error);
            }
        }
    }

    @Test
    public void legacyBedsStayDryPinsNeedASavedReleaseAndSiblingsKeepTheirShape() {
        CampusFacade wall = terrace(1);
        Bay next = wall.room.bay;
        CampusFloors base = original();
        Bay old = CampusRooms.layout(base, 20);
        Bay justBed = old.bed(0, 1, true).bay;
        CampusFloors prior = base.patch(20, justBed);
        assertArrayEquals(
            prior.encode(),
            CampusFloors.decode(prior.encode())
                .encode());
        assertEquals(
            0,
            CampusFloors.decode(prior.encode()).rooms.find(20)
                .room(0).terrace);
        assertEquals(prior.encode().length, wall.plan.floors.encode().length);
        assertTrue(
            old.room(1)
                .same(next.room(1)));
        assertEquals("pinned", next.terrace(0, 1, 2, true).error);
        Bay loose = next.edit(0, Action.PIN).bay;
        CampusFloors released = base.patch(20, loose);
        assertTrue(CampusLayout.allowed(wall.plan, wall.page, SiteReservations.EMPTY, released));
        CampusPlan second = wall.plan.attach(wall.page, "East", released);
        for (int side : new int[] { 0, 2 }) {
            CampusFloors change = base.patch(20, loose.terrace(0, 1, side, true).bay);
            assertFalse(CampusLayout.allowed(wall.plan, wall.page, SiteReservations.EMPTY, change));
            assertTrue(CampusLayout.allowed(second, wall.page, SiteReservations.EMPTY, change));
            if (side == 0) assertArrayEquals(prior.encode(), change.encode());
        }
        byte[] bytes = wall.plan.floors.encode();
        for (int i = 0; i < bytes.length; i++) if (bytes[i] != prior.encode()[i]) {
            assertEquals(32, bytes[i] ^ prior.encode()[i]);
            bytes[i] |= 96;
            assertNull(CampusFloors.decode(bytes));
        }
    }

    @Test
    public void onlyASavedSideCanResumeTheDryGuide() {
        CampusFacade wall = terrace(1);
        Choice wrong = new Choice(20, 0, 1, wall.choice.material, Section.TERRACE);
        assertNull(CampusFacade.select(wall.plan, wall.page, wrong));
        Request request = new Request(12, 1, null, null, wall.choice, false);
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            request.write(buffer);
            assertEquals(16, buffer.readableBytes());
            assertTrue(
                CampusDeckSync.decode(8, buffer)
                    .matches(request));
            buffer.readerIndex(0);
            buffer.setByte(14, Section.TERRACE.code << 4 | 2);
            assertNull(CampusDeckSync.decode(8, buffer));
        } finally {
            buffer.release();
        }
        CampusPaneBookmark mark = new CampusPaneBookmark(wall, 100);
        assertNotNull(mark.resolve(wall.plan, wall.page));
        assertNull(mark.resolve(wall.plan.attach(wall.page, "East"), wall.page));
        Survey shortPage = Survey.capture(wall.page.origin, wall.page.origin, p -> Cell.EARTH);
        assertNull(mark.resolve(wall.plan, shortPage));
        assertEquals(
            Issue.MARGIN,
            CampusFacade.select(wall.plan, shortPage, wall.choice)
                .review(SiteReservations.EMPTY, p -> { throw new AssertionError(); }).issue);
    }

    @Test
    public void countTwoSectorsOnceAndFinishTheChosenSideBeforeCrossingZero() {
        for (int side : new int[] { 1, 2 }) {
            CampusFacade wall = terrace(side);
            CampusFacade bed = CampusFacade
                .select(wall.plan, wall.page, new Choice(20, 0, 0, wall.choice.material, Section.BED));
            assertEquals(8, bed.points.size());
            Map<Pos, Integer> built = new HashMap<>();
            for (Point p : bed.points) built.put(p.pos, p.target.ordinal());
            Map<Pos, Integer> samples = new HashMap<>();
            Bill quote = wall.review(SiteReservations.EMPTY, p -> {
                assertNull(samples.put(p, 1));
                return wall.snapshot(p);
            });
            assertEquals(Issue.CLEAR, quote.issue);
            assertEquals(269, samples.size());
            assertEquals(36, quote.missing.size());
            assertEquals(CampusTerrace.COUNT, quote.missing.size());
            assertEquals(10, quote.glass);
            assertEquals(2, quote.lamps);
            assertEquals(4, wall.bed.terrace.count(Cell.HEDGE));
            assertEquals(20, wall.bed.terrace.count(wall.choice.material.cell));
            Point first = wall.bed.selected(wall, quote, false);
            Point other = wall.bed.nextSector(wall, quote, true);
            assertNotNull(other);
            assertNotEquals(first.pos.z < 0, other.pos.z < 0);
            assertSame(other, wall.bed.selected(wall, quote, false));
            boolean partial = side == 1;
            if (partial) built.put(first.pos, first.target.ordinal());
            boolean crossed = false;
            for (int n = partial ? 1 : 0; n <= 36; n++) {
                Bill live = wall.inspect(p -> built.getOrDefault(p, wall.snapshot(p)), false);
                assertEquals(Issue.CLEAR, live.issue);
                assertEquals(n, live.done);
                assertEquals(36 - n, live.missing.size());
                if (n == 36) break;
                Point p = live.missing.get(0);
                assertTrue(p.pos.x < 0);
                assertFalse(wall.bed.aisle(p.pos.x - wall.x, p.pos.z - wall.z));
                if (!crossed && (p.pos.z < 0) != (other.pos.z < 0)) {
                    assertSame(wall.points.get(partial ? 1 : 0), p);
                    crossed = true;
                }
                if (crossed) assertNotEquals(p.pos.z < 0, other.pos.z < 0);
                assertNull(built.put(p.pos, p.target.ordinal()));
            }
            assertTrue(crossed);
            for (int lane = 0; lane < 2; lane++) {
                Pos block = new Pos(0, wall.maxX(), 201, wall.z + 4 - lane);
                assertEquals(
                    Issue.RESCAN,
                    wall.review(
                        SiteReservations.EMPTY,
                        p -> p.equals(block) ? Cell.BLOCK.ordinal() : wall.snapshot(p)).issue);
                Bill stop = wall.inspect(
                    p -> p.equals(block) ? Cell.BLOCK.ordinal() : built.getOrDefault(p, wall.snapshot(p)),
                    false);
                assertEquals(Issue.HEIGHT, stop.issue);
                assertEquals(0, stop.done);
                assertTrue(stop.missing.isEmpty());
            }
            for (Cell cell : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE, Cell.NETWORK }) {
                assertEquals(
                    Issue.LOCK,
                    wall.inspect(p -> p.equals(first.pos) ? cell.ordinal() : wall.snapshot(p), false).issue);
            }
            Pos o = wall.page.origin;
            SiteReservations sites = SiteReservations.EMPTY
                .with(PlatformDraft.local(wall.page, first.pos.x - o.x, 0, first.pos.z - o.z, 1, 1), false);
            assertFalse(CampusLayout.allowed(START, wall.page, sites, wall.plan.floors));
            assertEquals(Issue.LOCK, wall.review(sites, p -> { throw new AssertionError(); }).issue);
        }
    }
}
