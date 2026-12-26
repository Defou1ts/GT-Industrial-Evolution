package com.gtie.forge;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.oredict.OreDictionary;

/** One plain item the last ME calculation lacked. It grants no permission to submit a job. */
final class StockInput {

    static final int BYTES = 16;
    static final int LIMIT = 64;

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

    // Single shortages keep their original payload. Only the new multi-input states carry a count.
    static void writeAll(PacketBuffer out, StockInput[] items) {
        if (items.length == 1) items[0].write(out);
        else writeList(out, items);
    }

    static void writeList(PacketBuffer out, StockInput[] items) {
        if (items.length < 1 || items.length > LIMIT) throw new IllegalArgumentException("Invalid shortage count");
        out.writeByte(items.length);
        for (StockInput item : items) item.write(out);
    }

    static StockInput[] readAll(PacketBuffer in, boolean multiple) {
        return multiple ? readList(in, 2) : readItems(in, 1);
    }

    static StockInput[] readList(PacketBuffer in, int minimum) {
        if (!in.isReadable()) return null;
        int count = in.readUnsignedByte();
        return count < minimum || count > LIMIT ? null : readItems(in, count);
    }

    private static StockInput[] readItems(PacketBuffer in, int count) {
        if (in.readableBytes() < count * BYTES) return null;
        StockInput[] items = new StockInput[count];
        for (int i = 0; i < count; i++) {
            items[i] = read(in);
            if (items[i] == null) return null;
            for (int j = 0; j < i; j++) if (StockTargets.matches(items[i].sample, items[j].sample)) return null;
        }
        return items;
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
