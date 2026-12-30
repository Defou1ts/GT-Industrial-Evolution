package com.gtie.forge;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.oredict.OreDictionary;

/** One shortage. Exact tags stay on the server, and hotbar hints grant no permission to submit. */
final class StockInput {

    static final int BYTES = 16;
    static final int LIMIT = 64;

    // The high half of the old damage word was zero. Keep zero for plain items, 1..9 for
    // an exact hotbar match and 10 for a tagged variant without a matching sample.
    private static final int NO_SAMPLE = 10;

    final ItemStack sample;
    final long missing;
    private final int variant;

    private StockInput(ItemStack sample, long missing, int variant) {
        this.sample = sample;
        this.missing = missing;
        this.variant = variant;
    }

    boolean tagged() {
        return variant != 0;
    }

    int hotbarSlot() {
        return variant == NO_SAMPLE ? 0 : variant;
    }

    static boolean supported(ItemStack sample) {
        return StockTargets.allowed(sample) && sample.getItemDamage() >= 0
            && sample.getItemDamage() < OreDictionary.WILDCARD_VALUE;
    }

    static StockInput of(ItemStack sample, long missing) {
        if (missing <= 0 || !supported(sample)) return null;
        return new StockInput(sample, missing, sample.hasTagCompound() ? NO_SAMPLE : 0);
    }

    // Single shortages keep their original payload. Only the new multi-input states carry a count.
    static void writeAll(PacketBuffer out, StockInput[] items, ItemStack[] hotbar) {
        if (items.length == 1) items[0].write(out, hotbar);
        else writeList(out, items, hotbar);
    }

    static void writeList(PacketBuffer out, StockInput[] items, ItemStack[] hotbar) {
        if (items.length < 1 || items.length > LIMIT) throw new IllegalArgumentException("Invalid shortage count");
        out.writeByte(items.length);
        for (StockInput item : items) item.write(out, hotbar);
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
            // Two distinct tags can have the same public item and damage and no local sample.
            if (items[i].variant == NO_SAMPLE) continue;
            for (int j = 0; j < i; j++)
                if (items[i].variant == items[j].variant && StockTargets.matches(items[i].sample, items[j].sample))
                    return null;
        }
        return items;
    }

    void write(PacketBuffer out, ItemStack[] hotbar) {
        int hint = variant;
        if (sample.hasTagCompound()) {
            for (int i = 0; i < Math.min(9, hotbar.length); i++) {
                if (!StockTargets.matches(sample, hotbar[i])) continue;
                hint = i + 1;
                break;
            }
        }
        out.writeInt(Item.getIdFromItem(sample.getItem()));
        out.writeShort(hint);
        out.writeShort(sample.getItemDamage());
        out.writeLong(missing);
    }

    static StockInput read(PacketBuffer in) {
        if (in.readableBytes() < BYTES) return null;
        Item item = Item.getItemById(in.readInt());
        int hint = in.readUnsignedShort();
        int damage = in.readUnsignedShort();
        long missing = in.readLong();
        if (item == null || hint > NO_SAMPLE || damage >= OreDictionary.WILDCARD_VALUE || missing <= 0) return null;
        ItemStack stack = new ItemStack(item, 1, damage);
        return supported(stack) ? new StockInput(stack, missing, hint) : null;
    }
}
