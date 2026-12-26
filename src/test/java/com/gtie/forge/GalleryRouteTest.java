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
