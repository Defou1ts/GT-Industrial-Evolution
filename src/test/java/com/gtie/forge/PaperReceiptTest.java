package com.gtie.forge;

import static net.minecraft.entity.player.EntityPlayer.PERSISTED_NBT_TAG;
import static org.junit.Assert.*;

import java.io.IOException;
import java.util.UUID;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

public class PaperReceiptTest {

    private final UUID guest = new UUID(4, 4);
    private final NBTTagCompound data = new NBTTagCompound();

    @Test
    public void survivesSerializationWithoutChangingOtherData() throws IOException {
        NBTTagCompound persistent = new NBTTagCompound();
        persistent.setInteger("otherMod", 42);
        data.setTag(PERSISTED_NBT_TAG, persistent);
        assertTrue(PaperReceipt.reserve(data, guest));
        NBTTagCompound loaded = CompressedStreamTools
            .func_152457_a(CompressedStreamTools.compress(data), new NBTSizeTracker(65536));
        assertEquals(
            42,
            loaded.getCompoundTag(PERSISTED_NBT_TAG)
                .getInteger("otherMod"));
        assertTrue(PaperReceipt.matches(loaded, guest));
        assertFalse(PaperReceipt.matches(loaded, new UUID(4, 5)));
        assertFalse(PaperReceipt.reserve(loaded, guest));
        assertEquals(data, loaded);
    }

    @Test
    public void invalidParentOrReceiptCannotBeReplaced() {
        data.setString(PERSISTED_NBT_TAG, "broken");
        rejected();
        NBTTagCompound persistent = new NBTTagCompound();
        data.setTag(PERSISTED_NBT_TAG, persistent);
        persistent.setInteger(PaperReceipt.KEY, 0);
        rejected();
        persistent.setTag(PaperReceipt.KEY, new NBTTagCompound());
        rejected();
    }

    @Test
    public void futureVersionOrWrongIdentityLocksTheReceipt() {
        assertTrue(PaperReceipt.reserve(data, guest));
        NBTTagCompound receipt = data.getCompoundTag(PERSISTED_NBT_TAG)
            .getCompoundTag(PaperReceipt.KEY);
        receipt.setInteger("version", 2);
        rejected();
        receipt.setInteger("version", 1);
        receipt.setString("quest", new UUID(5, 3).toString());
        rejected();
        receipt.setString("quest", PaperReceipt.QUEST.toString());
        receipt.removeTag("player");
        rejected();
        receipt.setInteger("player", 1);
        rejected();
        receipt.setString("player", guest.toString());
        receipt.setBoolean("quest", true);
        rejected();
    }

    private void rejected() {
        NBTTagCompound before = (NBTTagCompound) data.copy();
        assertFalse(PaperReceipt.matches(data, guest));
        assertFalse(PaperReceipt.reserve(data, guest));
        assertEquals(before, data);
    }
}
