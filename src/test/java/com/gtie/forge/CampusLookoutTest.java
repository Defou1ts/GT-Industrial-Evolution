package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusLookoutTest {

    private static final CampusPlan START = CampusPlan.start(new Pos(0, -1, 80, -1));
    private static final CampusFloors LEVELS = CampusFloors.EMPTY.edit(0, "Main", 80, 4)
        .edit(1, "Gallery", 84, 4);

    private static Pos at(int x, int k, int z) {
        return new Pos(0, START.west + x, 84 + k, START.north + z);
    }

    private static CampusFacade wall(int code, Pos changed, Cell type) {
        CampusLookout d = new CampusLookout(LEVELS, code);
        Survey page = Survey.capture(
            at(d.area.x - 1, 0, d.area.z - 1),
            at(d.area.x + d.area.width, 2, 86),
            p -> p.equals(changed) ? type : p.y == 84 && p.z >= START.north + 85 ? Cell.BRICK : Cell.AIR);
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(START.store(data, START.attach(page, "Hall", LEVELS.overlook(code))));
        return CampusFacade.select(CampusPlan.read((NBTTagCompound) data.copy(), null), page, d.choice());
    }

    @Test
    public void compactRoundTripAndLegacyOffice() {
        byte[] old = LEVELS.encode();
        assertArrayEquals(
            old,
            LEVELS.overlook(2)
                .overlook(0)
                .encode());
        assertNull(LEVELS.overlook(1));
        assertNull(LEVELS.overlook(4));
        assertNull(
            LEVELS.overlook(2)
                .edit(1, "Hall", 85, 4));
        assertNull(
            LEVELS.overlook(2)
                .edit(0, "Shop", 79, 4));
        assertEquals(
            2,
            LEVELS.overlook(2)
                .edit(1, "Hall", 84, 4).lookout);
        byte[] bytes = LEVELS.overlook(2)
            .encode();
        assertEquals(0x42, bytes[0] & 255);
        assertEquals(0xc0, bytes[1] & 255);
        assertEquals(0x80, bytes[2] & 255);
        bytes[2] = 0;
        assertNull(CampusFloors.decode(bytes));
        bytes[2] = (byte) 128;
        bytes[1] = (byte) 128;
        assertNull(CampusFloors.decode(bytes));
        CampusFloors all = LEVELS;
        for (int i = 2; i < CampusFloors.LIMIT; i++) all = all.edit(i, "Hall " + i, 80 + i * 4, 4);
        for (int pose = 0; pose < 24; pose++) for (int code = 2; code < CampusFloors.LIMIT * 2; code++) {
            CampusFloors office = all.place(pose, (pose + 4) % 24);
            CampusFloors decoded = CampusFloors.decode(
                office.overlook(code)
                    .encode());
            assertEquals(code, decoded.lookout);
            assertTrue(office.samePost(decoded));
            assertArrayEquals(
                office.encode(),
                decoded.overlook(0)
                    .encode());
        }
    }

    @Test
    public void bothDoorsAcrossZeroAndSectorSeams() {
        for (int code : new int[] { 2, 3 }) {
            CampusFacade w = wall(code, null, null);
            boolean east = code == 3;
            assertNotNull(w.frame);
            assertNotNull(new CampusPaneBookmark(w, 1).resolve(w.plan, w.page));
            assertNull(CampusFacade.select(w.plan, w.page, new CampusLookout(LEVELS, 5 - code).choice()));
            PacketBuffer out = new PacketBuffer(Unpooled.buffer());
            try {
                new CampusDeckSync.Request(1, 2, null, null, w.choice, true).write(out);
                assertEquals(16, out.readableBytes());
                assertTrue(CampusDeckSync.decode(8, out).wall.same(w.choice));
                out.readerIndex(0);
                out.setByte(14, 0xf2);
                assertNull(CampusDeckSync.decode(8, out));
            } finally {
                out.release();
            }
            Set<Pos> reads = new HashSet<>();
            Bill full = w.review(SiteReservations.EMPTY, p -> {
                assertTrue(reads.add(p));
                return w.snapshot(p);
            });
            assertEquals(Issue.CLEAR, full.issue);
            assertEquals(east ? 216 : 180, reads.size());
            assertEquals(east ? 48 : 40, full.missing.size());
            assertEquals(east ? 28 : 22, full.glass);
            assertEquals(4, full.lamps);
            Set<Pos> targets = new HashSet<>();
            for (Point point : full.missing) {
                assertTrue(targets.add(point.pos));
                assertTrue(reads.contains(point.pos));
                assertTrue(point.pos.z < START.north + 85);
            }
            CampusGardenScope scope = new CampusGardenScope(w);
            assertFalse(scope.hasParts());
            scope.next(full, false);
            assertEquals(east ? 32 : 26, scope.visible(full).missing.size());
            scope.next(full, true);
            int count = 0, sectors = 0;
            while (scope.sector() != -1) {
                assertTrue(++sectors <= 4);
                count += scope.visible(full).missing.size();
                scope.next(full, true);
            }
            assertEquals(4, sectors);
            assertEquals(east ? 32 : 26, count);
            scope.next(full, false);
            assertEquals(east ? 16 : 14, scope.visible(full).missing.size());
            Pos hidden = at(w.lookout.gate, 2, 81);
            assertEquals(
                Issue.RESCAN,
                w.review(SiteReservations.EMPTY, p -> p.equals(hidden) ? Cell.BRICK.ordinal() : w.snapshot(p)).issue);
            Bill stopped = w.inspect(p -> p.equals(hidden) ? Cell.PRIVATE.ordinal() : w.snapshot(p), false);
            assertEquals(Issue.LOCK, scope.visible(stopped).issue);
            scope.next(full, false);
            assertEquals(full, scope.visible(full));
        }
    }

    @Test
    public void refusesLostSupportsAndProtectsWholeMargin() {
        CampusFacade w = wall(2, at(63, 0, 84), Cell.QUARTZ);
        Bill bill = w.review(SiteReservations.EMPTY, w::snapshot);
        CampusFloors raised = LEVELS.edit(1, "Gallery", 85, 4)
            .overlook(2);
        assertFalse(CampusLayout.allowed(w.plan, w.page, SiteReservations.EMPTY, raised));
        assertEquals(1, bill.done);
        assertEquals(39, bill.missing.size());
        SiteReservations reserved = SiteReservations.EMPTY.with(PlatformDraft.local(w.page, 0, 0, 0, 1, 1), false);
        assertEquals(Issue.LOCK, w.review(reserved, p -> { throw new AssertionError(); }).issue);
        CampusFacade missing = wall(2, at(64, 0, 86), Cell.AIR);
        assertEquals(Issue.ANCHOR, missing.review(SiteReservations.EMPTY, missing::snapshot).issue);
        CampusFacade locked = wall(2, at(61, 2, 77), Cell.PRIVATE);
        assertEquals(Issue.LOCK, locked.review(SiteReservations.EMPTY, locked::snapshot).issue);
    }

    @Test
    public void approachMustRemainWalkableEvenForForgedEdits() {
        for (int code : new int[] { 2, 3 }) {
            CampusFacade w = wall(code, null, null);
            CampusLookout d = w.lookout;
            CampusLayout model = new CampusLayout(w.plan, w.plan.floors, w.page, SiteReservations.EMPTY);
            CampusLookout.Walk walk = d.new Walk(model);
            assertTrue(walk.unseen > 0);
            assertEquals(-1, walk.blocked);
            assertEquals(d.area.z + 1, walk.path.get(walk.end()).z);
            for (Pos obstacle : new Pos[] { at(d.east ? 86 : 58, 2, 86), at(d.gate + 1, 2, 82) }) {
                Survey page = Survey.capture(
                    at(d.east ? 75 : 54, 0, 77),
                    at(d.east ? 89 : 67, 2, 86),
                    p -> p.equals(obstacle) ? Cell.BRICK : Cell.AIR);
                CampusPlan plan = START.attach(page, "Hall", LEVELS);
                assertFalse(CampusLayout.allowed(plan, page, SiteReservations.EMPTY, LEVELS.overlook(code)));
                CampusLookout.Walk blocked = d.new Walk(new CampusLayout(plan, LEVELS, page, SiteReservations.EMPTY));
                assertEquals(obstacle, blocked.problem);
                assertTrue(blocked.blocked > 0);
                assertEquals(blocked.blocked - 1, blocked.end());
            }
        }
    }
}
