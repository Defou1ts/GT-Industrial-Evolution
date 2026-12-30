package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class SiteReservationsTest {

    private final Survey page = Survey.capture(new Pos(-1, -3, 60, 20), new Pos(-1, 12, 63, 25), pos -> Cell.AIR);
    private final PlatformDraft line = PlatformDraft.local(page, 0, 0, 0, 3, 2);

    @Test
    public void lineAndAisleSurviveNewSurveyUntilReleased() {
        NBTTagCompound player = new NBTTagCompound();
        assertTrue(line.save(player, PlatformDraft.EMPTY));
        assertTrue(SiteReservations.EMPTY.update(player, line.withFinish(Finish.QUARTZ), false));
        NBTTagCompound restart = (NBTTagCompound) player.copy();
        SiteReservations sites = SiteReservations.read(restart);
        assertTrue(line.same(PlatformDraft.read(restart)));
        assertTrue(sites.contains(-1, -1, 21));
        assertFalse(sites.contains(0, -1, 21));
        assertFalse(sites.contains(-1, 0, 21));
        PlatformDraft higher = PlatformDraft.local(page, 2, 2, 1, 2, 1);
        assertTrue(line.same(sites.intersecting(higher)));
        assertNull(sites.intersecting(PlatformDraft.local(page, 3, 1, 1, 3, 2)));
        assertFalse(SiteReservations.EMPTY.update(restart, higher, false));
        assertFalse(sites.update(restart, higher, false));
        assertFalse(sites.update(restart, higher, true));
        assertTrue(sites.update(restart, line, true));
        assertFalse(sites.update(restart, line, true));
        assertEquals(
            0,
            SiteReservations.read(restart)
                .size());
        assertTrue(line.same(PlatformDraft.read(restart)));
    }

    @Test
    public void boundedWireAndForeignFormatsFailClosed() {
        SiteReservations full = SiteReservations.EMPTY;
        for (int x = 0; x < 8; x++) full = full.with(PlatformDraft.local(page, x, 0, 1, 1, 1), false);
        assertNull(full.with(PlatformDraft.local(page, 8, 0, 1, 1, 1), false));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            full.write(buf);
            assertEquals(225, buf.readableBytes());
            assertEquals(
                8,
                SiteReservations.read(buf)
                    .size());
            buf.setIndex(0, 224);
            assertNull(SiteReservations.read(buf));
            buf.setIndex(0, 225);
            buf.setByte(0, 9);
            assertNull(SiteReservations.read(buf));
        } finally {
            buf.release();
        }
        NBTTagCompound data = new NBTTagCompound(), saved = new NBTTagCompound();
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, saved);
        for (int[] bad : new int[][] { {}, { 2 }, { 1, 0 }, { 1, 1, 0, 0, 257, 0, 1, 1 },
            { 1, 1, 0, 0, 0, 0, 1, 1, 1, 0, 0, 0, 0, 1, 1 } }) {
            saved.setIntArray(SiteReservations.KEY, bad);
            assertNull(SiteReservations.read(data));
            assertFalse(SiteReservations.EMPTY.update(data, line, false));
            assertArrayEquals(bad, saved.getIntArray(SiteReservations.KEY));
        }
    }

    @Test
    public void onlyKnownCurrentCellsCanBeReserved() {
        assertTrue(SiteReservations.visible(page, line, pos -> Cell.AIR));
        assertFalse(SiteReservations.visible(page, line, pos -> pos.x == -1 ? Cell.ACTIVE : Cell.AIR));
        for (Cell bad : new Cell[] { Cell.PRIVATE, Cell.UNSUPPORTED, Cell.UNKNOWN }) {
            Survey other = Survey.capture(page.origin, new Pos(-1, 12, 63, 25), p -> bad);
            assertFalse(SiteReservations.visible(other, line, p -> bad));
        }
    }

    @Test
    public void savedFinishesAreExactAndStableAcrossV1AndV2() {
        Survey deck = Survey.capture(
            page.origin,
            new Pos(-1, 12, 63, 25),
            pos -> pos.y > 60 ? Cell.AIR
                : pos.x == -3 ? Cell.PAVING : pos.x == -2 ? Cell.BRICK : pos.x == -1 ? Cell.QUARTZ : Cell.AIR);
        NBTTagCompound data = new NBTTagCompound();
        PlatformDraft prior = PlatformDraft.EMPTY;
        int slot = 0;
        for (Finish material : Finish.values()) {
            PlatformDraft design = line.withFinish(material);
            int[] raw = design.encode();
            assertEquals(slot == 0 ? 7 : 8, raw.length);
            assertEquals(slot == 0 ? 1 : 2, raw[0]);
            assertTrue(design.save(data, prior));
            assertTrue(
                PlatformBook.read(data)
                    .store(data, slot, "v" + slot, design));
            assertTrue(design.same(PlatformDraft.read(data)));
            PlatformDraft.Quote q = new PlatformDraft.Quote(deck, design);
            assertEquals(4, q.conflict);
            assertEquals(PlatformDraft.Mark.KEEP, q.marks[slot][0]);
            assertEquals(0, q.add);
            prior = design;
            slot++;
        }
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            PlatformBook.read(data)
                .write(buf);
            int size = buf.readableBytes();
            PlatformBook copy = PlatformBook.decode(buf);
            for (int i = 0; i < 3; i++) assertEquals(Finish.byCode(i), copy.plan(i).finish);
            buf.setIndex(0, size - 1);
            assertNull(PlatformBook.decode(buf));
        } finally {
            buf.release();
        }
        for (int value : new int[] { -1, 0, 3, Integer.MAX_VALUE })
            assertNull(PlatformDraft.decode(new int[] { 2, 0, 0, 1, 0, 2, 3, value }));
    }
}
