package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.function.ToIntFunction;

import net.minecraft.network.PacketBuffer;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class GalleryRouteTest {

    private static final Pos FIRST = new Pos(0, 0, 63, 0), LAST = new Pos(0, 7, 68, 6);
    private static final int AIR = Cell.AIR.ordinal();
    private static final int IN = MachineFaces.encode(Cell.IDLE, ForgeDirection.SOUTH, ForgeDirection.WEST)
        + MachineFaces.MV_OFFSET;

    private static int rig(Pos pos) {
        if (pos.y == 64 && (pos.x == 0 || pos.x == 7 ? pos.z == 2 : pos.z == 5)) return Cell.EARTH.ordinal();
        return AIR;
    }

    private static Survey page(ToIntFunction<Pos> sample) {
        return Survey.begin(FIRST, LAST)
            .sample(sample, 512);
    }

    private static Survey endpoints(int a, int b) {
        return page(
            pos -> pos.z == 4 && pos.y == 68 && pos.x == 2 ? a
                : pos.z == 4 && pos.y == 68 && pos.x == 5 ? b : rig(pos));
    }

    private final PlatformDraft plan = PlatformDraft.local(page(GalleryRouteTest::rig), 1, 1, 1, 6, 4)
        .withStyle(Gallery.FIRST + WorkshopBay.FACE);

    private GalleryRoute route(Survey survey, boolean me, boolean a, boolean b) {
        return new GalleryRoute(survey, plan, new WorkshopBay.Bill(survey, plan, null), me, a, b);
    }

    @Test
    public void elbowsCountOnceAndShaftChoiceChangesLength() {
        for (int mask = 0; mask < 8; mask++) {
            boolean me = mask >= 4, left = (mask & 1) != 0, right = (mask & 2) != 0;
            GalleryRoute r = route(endpoints(AIR, AIR), me, left, right);
            assertEquals(GalleryRoute.Contact.OPEN, r.left);
            assertEquals(GalleryRoute.Contact.OPEN, r.right);
            assertEquals(4 + (left ? 3 : 0) + (right ? 3 : 0), r.length);
            int cells = 0;
            for (int x = 0; x < 6; x++) for (int y = 0; y < 4; y++) for (int z = 0; z < 4; z++) {
                if (!r.contains(plan, x, y, z)) continue;
                assertEquals(Cell.AIR, Gallery.target(plan, x, y, z));
                assertEquals(3, z);
                cells++;
            }
            assertEquals(cells, r.length);
        }
        assertFalse(GalleryRoute.supports(plan.withStyle(Gallery.FIRST)));
        assertFalse(GalleryRoute.supports(plan.withStyle(1)));
        assertFalse(GalleryRoute.supports(plan.withStyle(0)));
    }

    @Test
    public void faceAndSupplySurviveWireButChangedPortsDoNotPassRecheck() {
        Survey full = endpoints(GalleryRoute.FEED, IN);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            full.write(buf);
            Survey copy = Survey.read(buf);
            assertEquals(IN, copy.code(5, 5, 4));
            assertEquals(ForgeDirection.SOUTH, MachineFaces.main(copy.code(5, 5, 4)));
            assertEquals(ForgeDirection.WEST, MachineFaces.output(copy.code(5, 5, 4)));
            assertEquals(Cell.IDLE, copy.at(2, 5, 4));
            assertFalse(
                MachineFaces.present(
                    MachineFaces.encode(Cell.ACTIVE, ForgeDirection.WEST, ForgeDirection.UP) + MachineFaces.MV_OFFSET));
            GalleryRoute r = route(copy, false, true, true);
            assertNull(r.problem);
            assertEquals(GalleryRoute.Contact.SOURCE, r.left);
            assertEquals(GalleryRoute.Contact.LOAD, r.right);
            assertEquals(20, r.loss());
            assertEquals("change", route(copy, true, true, true).problem);
            Survey flipped = endpoints(GalleryRoute.FEED + 2, IN);
            assertEquals("change", route(flipped, false, true, true).problem);
            assertFalse(plan.recheck(copy, pos -> flipped.code(pos.x, pos.y - 63, pos.z), false));
        } finally {
            buf.release();
        }
        assertEquals("pair", route(endpoints(IN, IN), false, true, true).problem);
        assertEquals("pair", route(endpoints(24, 24), false, true, true).problem);
        assertEquals("change", route(endpoints(24, IN - MachineFaces.MV_OFFSET), false, true, true).problem);
        assertEquals("change", route(endpoints(28, 29), true, true, true).problem);
        assertNull(route(endpoints(28, 30), true, true, true).problem);
    }

    private static int copper(ForgeDirection... sides) {
        int mask = 0;
        for (ForgeDirection side : sides) mask |= GalleryCopper.bit(side);
        return GalleryCopper.BASE + mask;
    }

    private static Survey wired(int... path) {
        return run(GalleryRoute.FEED, IN, path);
    }

    private static Survey run(int left, int right, int... path) {
        return page(pos -> {
            if (pos.z != 4 || pos.x < 2 || pos.x > 5) return rig(pos);
            if (pos.y == 68) return pos.x == 2 ? left : pos.x == 5 ? right : AIR;
            if (pos.y != 64 && (pos.x != 2 && pos.x != 5 || pos.y < 64)) return AIR;
            int index = pos.x == 2 ? 67 - pos.y : pos.x == 5 ? 6 + pos.y - 64 : 3 + pos.x - 2;
            return index < path.length ? path[index] : AIR;
        });
    }

    @Test
    public void installedCopperReducesTheBillButNotTheLossOrRepairCount() {
        int vertical = copper(ForgeDirection.UP, ForgeDirection.DOWN);
        int span = copper(ForgeDirection.WEST, ForgeDirection.EAST);
        int a = copper(ForgeDirection.UP, ForgeDirection.EAST);
        int b = copper(ForgeDirection.UP, ForgeDirection.WEST);
        int[] full = { vertical, vertical, vertical, a, span, span, b, vertical, vertical, vertical };
        for (int count = 0; count <= full.length; count++) {
            Survey page = wired(java.util.Arrays.copyOf(full, count));
            GalleryRoute r = route(page, false, true, true);
            assertNull(r.problem);
            assertEquals(10 - count, r.remaining());
            assertEquals(0, r.repairs());
            assertEquals(20, r.loss());
            int boxes = 0;
            for (int x = 1; x <= 4; x++)
                for (int y = 0; y < 4; y++) if (r.contains(plan, x, y, 3) && !r.placed(x, y)) boxes++;
            assertEquals(10 - count, boxes);
        }
        Survey original = wired(full);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            original.write(buf);
            Survey copy = Survey.read(buf);
            assertEquals(span, copy.code(3, 1, 4));
            assertEquals(0, route(copy, false, true, true).remaining());
            assertTrue(plan.recheck(copy, pos -> original.code(pos.x, pos.y - 63, pos.z), false));
            full[4] = copper(ForgeDirection.WEST);
            Survey loose = wired(full);
            assertFalse(plan.recheck(copy, pos -> loose.code(pos.x, pos.y - 63, pos.z), false));
            GalleryRoute fix = route(loose, false, true, true);
            assertEquals(1, fix.repairs());
            assertTrue(fix.reconnect(2, 0));
            assertEquals(0, fix.remaining());
            full[4] = AIR;
            GalleryRoute gap = route(wired(full), false, true, true);
            assertEquals(1, gap.remaining());
            assertEquals(0, gap.repairs());
            assertFalse(gap.placed(2, 0));
        } finally {
            buf.release();
        }
    }

    @Test
    public void glassUsesOnlyAuthorizedFacesInTheSurveyedPlane() {
        for (int mask = 0; mask < 64; mask++) {
            int code = GalleryRoute.encodeGlass(mask);
            if ((mask & (ForgeDirection.NORTH.flag | ForgeDirection.SOUTH.flag)) != 0) {
                assertEquals(Cell.UNSUPPORTED.ordinal(), code);
                continue;
            }
            assertTrue(GalleryRoute.glass(code));
            assertFalse(GalleryCopper.present(code));
            assertEquals(Cell.UNSUPPORTED, Survey.type(code));
            assertEquals(mask, GalleryRoute.connections(code));
        }
        assertFalse(GalleryRoute.cable(248));
        assertFalse(GalleryRoute.cable(255));
        int up = GalleryRoute.encodeGlass(ForgeDirection.UP.flag);
        int vertical = GalleryRoute.encodeGlass(ForgeDirection.UP.flag | ForgeDirection.DOWN.flag);
        int drive = GalleryRoute.DRIVE + 1;
        Survey original = run(drive, AIR, vertical, vertical, up);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            original.write(buf);
            Survey copy = Survey.read(buf);
            GalleryRoute path = route(copy, true, true, true);
            assertEquals(GalleryRoute.Contact.ME, path.left);
            assertEquals(10, path.length);
            assertEquals(7, path.remaining());
            assertEquals(0, path.repairs());
            for (int y = 0; y <= 3; y++) assertEquals(y > 0, path.placed(1, y));
            assertTrue(plan.recheck(copy, pos -> original.code(pos.x, pos.y - 63, pos.z), false));
            Survey loose = run(drive, AIR, vertical, up, up);
            assertFalse(plan.recheck(copy, pos -> loose.code(pos.x, pos.y - 63, pos.z), false));
            assertTrue(route(loose, true, true, true).reconnect(1, 2));
            for (Cell state : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED, Cell.AIR }) {
                Survey changed = run(drive, AIR, vertical, vertical, state.ordinal());
                assertFalse(plan.recheck(copy, pos -> changed.code(pos.x, pos.y - 63, pos.z), false));
                if (state != Cell.AIR) assertEquals(0, route(changed, true, true, true).length);
            }
        } finally {
            buf.release();
        }
        assertEquals("height", route(original, true, false, true).problem);
        assertEquals("occupied", route(run(drive, AIR, vertical, copper()), true, true, true).problem);
        assertEquals("glass_here", route(wired(up), false, true, true).problem);
        int east = GalleryRoute.encodeGlass(ForgeDirection.EAST.flag);
        assertEquals("branch", route(run(drive, AIR, east), true, true, true).problem);
        Survey aisle = page(pos -> pos.x == 2 && pos.z == 2 && pos.y == 66 ? up : rig(pos));
        assertFalse(new WorkshopBay.Bill(aisle, plan, null).clear());
    }

    @Test
    public void isolatedCableCanRetainItsPlacementFaceUntilSync() {
        GalleryCopper.Observation view = new GalleryCopper.Observation(15);
        assertTrue(view.stable(1, 1, 1, copper()));
        assertTrue(view.stable(1, 1, 1, copper()));
        assertFalse(view.stable(1, 1, 2, copper()));
        assertFalse(view.stable(1, 2, 3, copper()));
        assertFalse(view.stable(1, 3, 1, copper(ForgeDirection.UP)));
        assertTrue(view.stable(1, 1, 0, copper()));
        assertFalse(view.stable(1, 1, 1, copper()));
        assertTrue(view.stable(13, 3, ForgeDirection.UP.flag, copper(ForgeDirection.UP)));
        assertFalse(view.stable(13, 3, 0, copper(ForgeDirection.UP)));
    }

    @Test
    public void incompatibleRunsCannotConsumeTheDuctOrBypassAccess() {
        assertEquals("branch", route(wired(copper(ForgeDirection.NORTH)), false, true, true).problem);
        assertEquals("height", route(wired(copper()), false, false, true).problem);
        assertEquals("occupied", route(wired(copper()), true, false, false).problem);
        assertEquals("branch", route(wired(AIR, AIR, AIR, copper(ForgeDirection.DOWN)), false, true, true).problem);
        GalleryRoute bottom = route(wired(AIR, AIR, AIR, copper(ForgeDirection.DOWN)), false, false, false);
        assertEquals(3, bottom.remaining());
        assertEquals(0, bottom.repairs());
        assertEquals(1, route(wired(copper(ForgeDirection.DOWN)), false, true, true).repairs());
        Survey cable = wired(copper());
        for (Cell state : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED }) {
            Survey changed = wired(state.ordinal());
            assertFalse(plan.recheck(cable, pos -> changed.code(pos.x, pos.y - 63, pos.z), false));
            assertEquals(0, route(changed, false, true, true).length);
        }
        Survey aisle = page(pos -> pos.x == 2 && pos.z == 2 && pos.y == 66 ? copper() : rig(pos));
        assertFalse(new WorkshopBay.Bill(aisle, plan, null).clear());
        assertEquals(Cell.UNSUPPORTED, Survey.type(copper()));
        assertFalse(GalleryCopper.present(GalleryCopper.BASE + 64));
    }

    @Test
    public void rejectTruncatedSurveyObstructionAndAccessConflicts() {
        Survey cut = Survey.begin(FIRST, new Pos(0, 7, 67, 6))
            .sample(GalleryRouteTest::rig, 512);
        assertEquals("extend", route(cut, false, true, true).problem);
        assertEquals(4, route(cut, true, false, false).length);
        for (Cell cell : new Cell[] { Cell.UNKNOWN, Cell.PRIVATE, Cell.UNSUPPORTED, Cell.BLOCK }) {
            Survey obstacle = page(pos -> pos.x == 2 && pos.y == 66 && pos.z == 4 ? cell.ordinal() : rig(pos));
            assertEquals(0, route(obstacle, false, true, true).length);
            assertFalse(
                plan.recheck(page(GalleryRouteTest::rig), pos -> obstacle.code(pos.x, pos.y - 63, pos.z), false));
        }
        int down = MachineFaces.encode(Cell.IDLE, ForgeDirection.SOUTH, ForgeDirection.DOWN);
        assertEquals("protected", route(endpoints(down, AIR), false, true, true).problem);
        int panel = MachineFaces.encode(Cell.ACTIVE, ForgeDirection.NORTH, ForgeDirection.WEST);
        Survey approach = page(pos -> pos.x == 3 && pos.y == 64 && pos.z == 6 ? panel : rig(pos));
        assertTrue(new WorkshopBay.Bill(approach, plan, null).clear());
        assertEquals("protected", route(approach, true, false, false).problem);
    }
}
