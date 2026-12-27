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

import java.util.HashSet;
import java.util.Set;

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
        Survey page = Survey.begin(pos(68, 80, 78), pos(80, 84, 89))
            .sample(p -> p.equals(INPUT) ? LOAD : p.equals(buffer) ? code : 0, 780);
        CampusFloors floors = CampusFloors.EMPTY.edit(0, "Shop", 80, height);
        CampusRooms.Bay bay = CampusRooms.layout(floors, 30)
            .edit(0, CampusRooms.Action.PIN).bay;
        CampusPlan plan = ROOT.attach(page, "Mill", floors.patch(30, bay));
        CampusService s = CampusPassage.select(plan, page, SiteReservations.EMPTY, 30, 0, null, 0, false, null);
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
}
