package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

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
        assertFalse(draft.unchanged(page, Survey.capture(min, max, p -> Cell.AIR)));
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
