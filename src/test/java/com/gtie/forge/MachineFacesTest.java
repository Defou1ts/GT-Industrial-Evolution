package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.ToIntFunction;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class MachineFacesTest {

    private final Pos start = new Pos(0, 0, 60, 0);
    private final Pos end = new Pos(0, 9, 65, 6);
    private final Pos north = new Pos(0, 3, 62, 0);
    private static final ForgeDirection SOUTH = ForgeDirection.SOUTH, WEST = ForgeDirection.WEST;
    private static final int PANEL = MachineFaces.encode(Cell.ACTIVE, SOUTH, WEST);

    private Survey sample(Pos machine, int code) {
        return Survey.begin(start, end)
            .sample(pos -> machine.equals(pos) ? code : Cell.AIR.ordinal(), 8192);
    }

    @Test
    public void authorizedFacesStayInOneByteAndMalformedPairsAreRejected() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (ForgeDirection main : ForgeDirection.VALID_DIRECTIONS)
                for (ForgeDirection output : ForgeDirection.VALID_DIRECTIONS)
                    for (Cell type : new Cell[] { Cell.IDLE, Cell.ACTIVE }) {
                        int code = MachineFaces.encode(type, main, output);
                        if (main == output || main.offsetY != 0) {
                            assertEquals(type.ordinal(), code);
                            continue;
                        }
                        Survey.begin(start, start)
                            .sample(pos -> code, 1)
                            .write(buf);
                        assertEquals(20, buf.readableBytes());
                        Survey page = Survey.read(buf);
                        assertEquals(type, page.at(0, 0, 0));
                        assertEquals(main, MachineFaces.main(page.code(0, 0, 0)));
                        assertEquals(output, MachineFaces.output(page.code(0, 0, 0)));
                        buf.clear();
                    }
            assertEquals(Cell.PRIVATE.ordinal(), MachineFaces.encode(Cell.PRIVATE, SOUTH, WEST));
            assertEquals(Cell.ACTIVE.ordinal(), MachineFaces.encode(Cell.ACTIVE, ForgeDirection.UNKNOWN, WEST));
            for (int raw : new int[] { 31, 32, 60, 61, 104, 255 }) {
                Survey.begin(start, start)
                    .sample(pos -> raw, 1)
                    .write(buf);
                assertNull(Survey.read(buf));
                buf.clear();
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void moveFacadeOrOpenAisleAndRecheckTheRealFace() {
        Survey page = sample(north, PANEL);
        PlatformDraft plan = PlatformDraft.local(page, 2, 1, 2, 6, 2)
            .withStyle(1);
        WorkshopBay.Bill bill = new WorkshopBay.Bill(page, plan, null);
        assertEquals(north, bill.conflict);
        assertEquals(1, bill.ports);
        assertEquals(0, bill.edge + bill.blocked + bill.aisle);
        assertFalse(bill.outlet);
        assertFalse(bill.clear());
        assertTrue(new WorkshopBay.Bill(page, plan.withStyle(9), null).clear());
        assertTrue(
            new WorkshopBay.Bill(
                page,
                PlatformDraft.local(page, 2, 1, 3, 6, 2)
                    .withStyle(1),
                null).clear());
        int facingAway = MachineFaces.encode(Cell.ACTIVE, ForgeDirection.NORTH, WEST);
        Survey safe = sample(north, facingAway);
        assertTrue(plan.recheck(safe, p -> north.equals(p) ? facingAway : 0, false));
        assertFalse(plan.recheck(safe, p -> north.equals(p) ? PANEL : 0, false));
        assertFalse(plan.recheck(safe, p -> north.equals(p) ? Cell.PRIVATE.ordinal() : 0, false));
        for (Cell blocked : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE, Cell.UNSUPPORTED, Cell.IDLE })
            assertFalse(new WorkshopBay.Bill(sample(north, blocked.ordinal()), plan, null).clear());
    }

    @Test
    public void serviceOutputAndVerticalPortsRespectTheReadBudget() {
        int outlet = MachineFaces.encode(Cell.IDLE, WEST, SOUTH);
        Survey page = sample(north, outlet);
        PlatformDraft plan = PlatformDraft.local(page, 2, 1, 2, 6, 2)
            .withStyle(1);
        WorkshopBay.Bill bill = new WorkshopBay.Bill(page, plan, null);
        assertTrue(bill.outlet);
        assertEquals(SOUTH, bill.face);
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            int code = MachineFaces.encode(Cell.ACTIVE, side.offsetX == 0 ? WEST : SOUTH, side);
            Pos machine = new Pos(
                0,
                side.offsetX > 0 ? 0 : side.offsetX < 0 ? 9 : 3,
                side.offsetY > 0 ? 60 : side.offsetY < 0 ? 65 : 61,
                side.offsetZ > 0 ? 0 : side.offsetZ < 0 ? 5 : 2);
            WorkshopBay.Bill rejected = new WorkshopBay.Bill(sample(machine, code), plan, null);
            assertEquals(side, rejected.face);
            assertTrue(rejected.outlet);
        }
        Survey max = Survey.begin(start, new Pos(0, 18, 65, 9))
            .sample(pos -> 0, 8192);
        PlatformDraft large = PlatformDraft.local(max, 2, 1, 2, 15, 6)
            .withStyle(1);
        AtomicInteger reads = new AtomicInteger();
        ToIntFunction<Pos> scan = pos -> {
            reads.incrementAndGet();
            return Cell.AIR.ordinal();
        };
        assertTrue(large.recheck(max, scan, false));
        assertEquals(892, reads.get());
        assertFalse(large.recheck(max, scan, true));
        assertEquals(892, reads.get());
    }

    @Test
    public void captionFollowsExactNamedCopyAndLightUsesOnlyTheAisle() {
        Survey page = sample(north, PANEL);
        PlatformDraft plan = PlatformDraft.local(page, 2, 1, 3, 6, 2)
            .withStyle(1);
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(plan.save(data, PlatformDraft.EMPTY));
        assertTrue(
            PlatformBook.read(data)
                .store(data, 0, "Bay A", plan));
        assertTrue(
            PlatformBook.read(data)
                .store(data, 1, "Цех 2", plan));
        PlatformBook book = PlatformBook.read(data);
        assertEquals("Цех 2", book.label(plan, 1));
        assertEquals("Bay A", book.label(PlatformDraft.read(data), -1));
        assertEquals("", book.label(plan.withStyle(4), 1));
        assertEquals(12, plan.bay.aisleLight(plan));
        Survey deep = Survey.capture(start, new Pos(0, 9, 65, 9), pos -> Cell.AIR);
        for (int style = 1; style <= 16; style++) {
            PlatformDraft bay = PlatformDraft.local(deep, 2, 1, 2, 6, 6)
                .withStyle(style);
            assertEquals(8, bay.bay.aisleLight(bay));
        }
    }
}
