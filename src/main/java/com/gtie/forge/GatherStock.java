package com.gtie.forge;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

/** Physical ingredients for one saved pair. Availability is not a transfer quote. */
final class GatherStock {

    final ItemStack[] inputs;
    final int[] sides;
    final boolean manual;
    final int[] held = new int[2], first = new int[2], second = new int[2];
    private final long received = System.nanoTime();

    GatherStock(ItemStack a, ItemStack b, int firstSide, int secondSide, boolean manual) {
        this.manual = manual;
        inputs = new ItemStack[] { a.copy(), b.copy() };
        sides = new int[] { firstSide, secondSide };
    }

    int total(int lane) {
        return held[lane] + first[lane] + second[lane];
    }

    int missing(int lane) {
        return Math.max(0, inputs[lane].stackSize - total(lane));
    }

    boolean shortOfStock() {
        return missing(0) + missing(1) > 0;
    }

    boolean staged() {
        return held[0] >= inputs[0].stackSize && held[1] >= inputs[1].stackSize;
    }

    boolean fresh() {
        return System.nanoTime() - received < 2500000000L;
    }

    void write(PacketBuffer buf) {
        for (ItemStack input : inputs) PatternPage.writeStack(buf, input);
        buf.writeByte(sides[0])
            .writeByte(sides[1])
            .writeBoolean(manual);
        for (int i = 0; i < 2; i++) buf.writeByte(held[i])
            .writeShort(first[i])
            .writeShort(second[i]);
    }

    static GatherStock read(PacketBuffer buf) {
        if (buf.readableBytes() != 27) return null;
        try {
            ItemStack a = PatternPage.readStack(buf), b = PatternPage.readStack(buf);
            int side = buf.readUnsignedByte(), other = buf.readUnsignedByte();
            if (!BendingRecipe.plain(a) || !BendingRecipe.plain(b)
                || a.isItemEqual(b)
                || side < 2
                || side > 5
                || other < 2
                || other > 5
                || side == other) return null;
            int manual = buf.readUnsignedByte();
            if (manual > 1) return null;
            GatherStock stock = new GatherStock(a, b, side, other, manual == 1);
            for (int i = 0; i < 2; i++) {
                stock.held[i] = buf.readUnsignedByte();
                stock.first[i] = buf.readUnsignedShort();
                stock.second[i] = buf.readUnsignedShort();
                int limit = Math.min(64, stock.inputs[i].getMaxStackSize());
                if (stock.held[i] > limit || stock.first[i] > BufferOffer.SLOTS * limit
                    || stock.second[i] > BufferOffer.SLOTS * limit) return null;
            }
            return stock;
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }
}
