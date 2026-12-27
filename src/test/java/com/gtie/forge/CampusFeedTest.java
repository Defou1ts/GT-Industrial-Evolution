package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.DOWN;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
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
        CampusFloors levels = CampusFloors.EMPTY.edit(0, "Shop", 80, 5);
        CampusRooms.Bay bay = CampusRooms.layout(levels, 30)
            .edit(0, CampusRooms.Action.PIN).bay;
        CampusPlan plan = INITIAL.attach(page, "Mill", levels.patch(30, bay));
        return CampusPassage.select(plan, page, SiteReservations.EMPTY, 30, 0, null, 0, false, null);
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
}
