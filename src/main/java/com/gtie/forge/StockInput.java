package com.gtie.forge;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.oredict.OreDictionary;

/** One plain item the last ME calculation lacked. It grants no permission to submit a job. */
final class StockInput {

    static final int BYTES = 16;

    final ItemStack sample;
    final long missing;

    private StockInput(ItemStack sample, long missing) {
        this.sample = sample;
        this.missing = missing;
    }

    static boolean plain(ItemStack sample) {
        return sample != null && !sample.hasTagCompound()
            && StockTargets.allowed(sample)
            && sample.getItemDamage() >= 0
            && sample.getItemDamage() < OreDictionary.WILDCARD_VALUE;
    }

    static StockInput of(ItemStack sample, long missing) {
        return missing > 0 && plain(sample) ? new StockInput(sample, missing) : null;
    }

    void write(PacketBuffer out) {
        out.writeInt(Item.getIdFromItem(sample.getItem()));
        out.writeInt(sample.getItemDamage());
        out.writeLong(missing);
    }

    static StockInput read(PacketBuffer in) {
        if (in.readableBytes() < BYTES) return null;
        Item item = Item.getItemById(in.readInt());
        int damage = in.readInt();
        long missing = in.readLong();
        if (item == null || damage < 0 || damage >= OreDictionary.WILDCARD_VALUE) return null;
        return of(new ItemStack(item, 1, damage), missing);
    }
}
