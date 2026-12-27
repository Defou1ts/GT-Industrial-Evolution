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
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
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
