package com.gtie.forge;

import static net.minecraft.entity.player.EntityPlayer.PERSISTED_NBT_TAG;

import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;

/** One synthetic quest only. Keep its receipt in the same player snapshot as the inventory. */
final class PaperReceipt {

    static final UUID QUEST = new UUID(5, 2);
    static final String KEY = "gtiesmoke:paper";

    private PaperReceipt() {}

    static boolean available(NBTTagCompound data) {
        // A damaged parent or any existing record (including future versions) blocks delivery.
        if (!data.hasKey(PERSISTED_NBT_TAG)) return true;
        return data.hasKey(PERSISTED_NBT_TAG, 10) && !data.getCompoundTag(PERSISTED_NBT_TAG)
            .hasKey(KEY);
    }

    static boolean reserve(NBTTagCompound data, UUID owner) {
        if (!available(data)) return false;
        NBTTagCompound persistent = data.getCompoundTag(PERSISTED_NBT_TAG);
        NBTTagCompound receipt = new NBTTagCompound();
        receipt.setInteger("version", 1);
        receipt.setString("player", owner.toString());
        receipt.setString("quest", QUEST.toString());
        persistent.setTag(KEY, receipt);
        data.setTag(PERSISTED_NBT_TAG, persistent);
        return true;
    }

    static boolean matches(NBTTagCompound data, UUID owner) {
        if (!data.hasKey(PERSISTED_NBT_TAG, 10)) return false;
        NBTTagCompound persistent = data.getCompoundTag(PERSISTED_NBT_TAG);
        if (!persistent.hasKey(KEY, 10)) return false;
        NBTTagCompound receipt = persistent.getCompoundTag(KEY);
        return receipt.hasKey("version", 3) && receipt.getInteger("version") == 1
            && receipt.hasKey("player", 8)
            && receipt.hasKey("quest", 8)
            && owner.toString()
                .equals(receipt.getString("player"))
            && QUEST.toString()
                .equals(receipt.getString("quest"));
    }
}
