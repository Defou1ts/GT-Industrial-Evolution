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
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class PlatformDraftTest {

    private final Pos min = new Pos(-1, -5, 134, 10), max = new Pos(-1, 0, 137, 10);
    private final Survey page = Survey.capture(min, max, p -> {
        if (p.y == 136 && p.x == -3) return Cell.BLOCK;
        if (p.y != 134) return Cell.AIR;
        switch (p.x) {
            case -5:
                return Cell.ACTIVE;
            case -4:
                return Cell.PAVING;
            case -3:
                return Cell.AIR;
            case -2:
                return Cell.PRIVATE;
            case -1:
                return Cell.UNSUPPORTED;
            default:
                return Cell.UNKNOWN;
        }
    });

    @Test
    public void quoteChecksFloorAndStandingRoomWithoutCreditForUnknowns() {
        PlatformDraft draft = PlatformDraft.local(page, 0, 0, 0, 6, 1);
        PlatformDraft.Quote q = new PlatformDraft.Quote(page, draft);
        assertEquals(1, q.add);
        assertEquals(1, q.conflict);
        assertEquals(1, q.low);
        assertEquals(3, q.unknown);
        assertEquals(PlatformDraft.Mark.KEEP, q.marks[1][0]);
        PlatformDraft.Quote high = new PlatformDraft.Quote(page, PlatformDraft.local(page, 0, 3, 0, 6, 1));
        assertEquals(6, high.unknown);
        assertEquals(0, high.conflict);
        assertFalse(draft.unchanged(page, p -> Cell.AIR, false));
        assertNull(PlatformDraft.local(page, 0, 0, 0, Integer.MAX_VALUE, 1));
        assertNull(PlatformDraft.local(page, -1, 0, 0, 2, 1));
    }

    @Test
    public void reopenAgainstNewSurveyAndRefuseStaleReplacement() {
        NBTTagCompound data = new NBTTagCompound(), old = new NBTTagCompound();
        old.setInteger("other", 42);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, old);
        PlatformDraft draft = PlatformDraft.local(page, 1, 0, 0, 2, 1);
        assertTrue(draft.save(data, PlatformDraft.EMPTY));
        PlatformDraft second = PlatformDraft.local(page, 0, 1, 0, 3, 1);
        assertFalse(second.save(data, PlatformDraft.EMPTY));
        PlatformDraft saved = PlatformDraft.read((NBTTagCompound) data.copy());
        assertArrayEquals(draft.encode(), saved.encode());
        Survey larger = Survey.capture(new Pos(-1, -6, 133, 9), max, p -> Cell.AIR);
        assertTrue(saved.fits(larger));
        assertEquals(2, new PlatformDraft.Quote(larger, saved).add);
        assertFalse(saved.fits(Survey.capture(min, min, p -> Cell.AIR)));
        assertFalse(saved.fits(Survey.capture(new Pos(0, -5, 134, 10), new Pos(0, 0, 137, 10), p -> Cell.AIR)));
        assertTrue(second.save(data, saved));
        assertEquals(
            42,
            data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
                .getInteger("other"));
    }

    @Test
    public void compareGroundWithoutReusingCutMaterial() {
        int[] heights = { 62, 63, 64, 63, 65, 62, 64, 63, 63 };
        Pos a = new Pos(0, 0, 61, 0), b = new Pos(0, 2, 66, 2);
        Survey land = Survey.capture(a, b, pos -> pos.y <= heights[pos.z * 3 + pos.x] ? Cell.EARTH : Cell.AIR);
        PlatformDraft area = PlatformDraft.local(land, 0, 2, 0, 3, 3);
        PlatformGrade low = new PlatformGrade(land, area, 63, null), high = new PlatformGrade(land, area, 64, null);
        assertTrue(low.complete() && high.complete());
        assertEquals(4, low.cut);
        assertEquals(2, low.fill);
        assertEquals(1, high.cut);
        assertEquals(8, high.fill);
        for (int y = 63; y <= 64; y++) {
            PlatformGrade pinned = new PlatformGrade(land, area, y, new Pos(0, 1, 65, 1));
            assertEquals(1, pinned.blocked);
            assertFalse(pinned.complete());
        }
        for (Cell cell : new Cell[] { Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.PRIVATE, Cell.ACTIVE, Cell.BLOCK,
            Cell.AIR }) {
            java.util.function.Function<Pos, Cell> changed = pos -> pos.x == 1 && pos.y == 61 && pos.z == 1 ? cell
                : land.at(pos.x, pos.y - 61, pos.z);
            PlatformGrade grade = new PlatformGrade(Survey.capture(a, b, changed), area, 63, null);
            assertFalse(grade.complete());
            assertEquals(1, grade.blocked + grade.unknown);
            assertEquals(
                cell == Cell.UNKNOWN || cell == Cell.PRIVATE || cell == Cell.UNSUPPORTED ? 1 : 0,
                grade.unknown);
            assertTrue(area.unchanged(land, changed, false));
            assertFalse(area.unchanged(land, changed, true));
        }
        assertFalse(new PlatformGrade(land, area, 65, null).complete());
    }

    @Test
    public void namedVersionsRoundTripAndRefuseStaleChanges() {
        NBTTagCompound data = new NBTTagCompound();
        PlatformDraft a = PlatformDraft.local(page, 1, 0, 0, 2, 1), b = PlatformDraft.local(page, 2, 0, 0, 1, 1);
        assertTrue(a.save(data, PlatformDraft.EMPTY));
        PlatformBook old = PlatformBook.read(data);
        assertTrue(old.store(data, 0, "Цех 1", a));
        assertFalse(old.store(data, 0, "Stale", a));
        assertTrue(b.save(data, a));
        assertFalse(old.store(data, 1, "Old active", a));
        assertFalse(old.store(data, 3, "Bounds", b));
        assertFalse(old.store(data, 1, "§cText", b));
        assertTrue(old.store(data, 1, "Halle 2", b));
        PlatformBook saved = PlatformBook.read((NBTTagCompound) data.copy());
        PacketBuffer wire = new PacketBuffer(Unpooled.buffer());
        try {
            saved.write(wire);
            int length = wire.readableBytes();
            PlatformBook copy = PlatformBook.decode(wire);
            assertEquals("Цех 1", copy.name(0));
            assertTrue(a.same(copy.plan(0)));
            assertTrue(b.same(copy.plan(1)));
            assertNull(copy.plan(2));
            assertTrue(b.same(PlatformDraft.read(data)));
            wire.setIndex(0, length - 1);
            assertNull(PlatformBook.decode(wire));
            wire.setIndex(0, length);
            wire.writeByte(3);
            assertNull(PlatformBook.decode(wire));
        } finally {
            wire.release();
        }
        NBTTagCompound tag = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getCompoundTag(PlatformBook.KEY);
        tag.setInteger("version", 2);
        assertNull(PlatformBook.read(data));
        assertFalse(saved.store(data, 0, "Future", b));
        assertEquals("Цех 1", tag.getString("name0"));
    }

    @Test
    public void invalidOrNewerPlanRemainsIntact() {
        NBTTagCompound data = new NBTTagCompound(), persisted = new NBTTagCompound();
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
        PlatformDraft draft = PlatformDraft.local(page, 0, 0, 0, 1, 1);
        for (int[] invalid : new int[][] { new int[0], new int[] { 2, 0, 0, 0, 0, 1, 1 },
            new int[] { 1, 0, 0, 0, 0, 0, 1 }, new int[] { 1, 0, 30000000, 2, 2, 1, 1 } }) {
            persisted.setIntArray(PlatformDraft.KEY, invalid);
            assertNull(PlatformDraft.read(data));
            assertFalse(draft.save(data, PlatformDraft.EMPTY));
            assertArrayEquals(invalid, persisted.getIntArray(PlatformDraft.KEY));
        }
    }
}
