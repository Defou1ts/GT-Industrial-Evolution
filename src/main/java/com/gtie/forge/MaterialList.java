package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.FabricationPlan.Lane;

/** A snapshot of ingredients for two different recipes. No inlet slots, pending load or order command. */
final class MaterialList {

    // Outside the preset mode range. Only used in the opening payload.
    static final int TAG = 153;
    private static final int POCKET_SLOTS = 36;
    final Pos inlet;
    final SupplyPlan stock;
    final Lane[] recipes;
    final int[] pocket = new int[2];

    private MaterialList(Pos inlet, SupplyPlan stock, Lane bend, Lane wire) {
        this.inlet = inlet;
        this.stock = stock;
        recipes = new Lane[] { bend, wire };
    }

    static MaterialList count(EntityPlayer owner, Pos inlet, SupplyPlan stock, Lane bend, Lane wire) {
        MaterialList result = new MaterialList(inlet, stock, bend, wire);
        // A matching item in the bag is available to bring, never counted as finished stock.
        for (int slot = 0; slot < POCKET_SLOTS; slot++) {
            ItemStack stack = owner.inventory.mainInventory[slot];
            if (!BendingRecipe.plain(stack)) continue;
            if (stack.isItemEqual(bend.feed)) result.pocket[0] += stack.stackSize;
            else if (stack.isItemEqual(wire.feed)) result.pocket[1] += stack.stackSize;
        }
        return result;
    }

    static int runs(int missing, int perCycle) {
        return missing <= 0 ? 0 : 1 + (missing - 1) / perCycle;
    }

    int cycles(int i) {
        return runs(stock.missing(i), recipes[i].forecast.stackSize);
    }

    int quantity(int i) {
        return cycles(i) * recipes[i].feed.stackSize;
    }

    int bring(int i) {
        return Math.max(0, quantity(i) - pocket[i]);
    }

    boolean exceedsStack() {
        for (int i = 0; i < 2; i++) {
            Lane recipe = recipes[i];
            if (quantity(i) > Math.min(64, recipe.feed.getMaxStackSize())
                || cycles(i) * recipe.forecast.stackSize > Math.min(64, recipe.forecast.getMaxStackSize())) return true;
        }
        return false;
    }

    long energy(int i) {
        return (long) cycles(i) * recipes[i].rate * recipes[i].ticks;
    }

    void write(PacketBuffer buf) {
        buf.writeByte(TAG)
            .writeInt(inlet.x)
            .writeInt(inlet.y)
            .writeInt(inlet.z);
        for (Lane recipe : recipes) {
            PatternPage.writeStack(buf, recipe.feed);
            PatternPage.writeStack(buf, recipe.forecast);
            buf.writeInt(recipe.rate)
                .writeInt(recipe.ticks);
        }
        stock.writeStock(buf);
        for (int i = 0; i < 2; i++) buf.writeShort(pocket[i])
            .writeByte(stock.required[i]);
    }

    static MaterialList read(PacketBuffer buf, int dimension) {
        try {
            if (buf.readUnsignedByte() != TAG) return null;
            Pos start = new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt());
            Lane[] rows = new Lane[2];
            for (int i = 0; i < 2; i++) {
                ItemStack feed = PatternPage.readStack(buf), product = PatternPage.readStack(buf);
                int rate = buf.readInt(), ticks = buf.readInt();
                if (!BendingRecipe.plain(feed) || !BendingRecipe.plain(product) || rate < 1 || rate > 512 || ticks < 1)
                    return null;
                rows[i] = new Lane(0, feed, product, rate, ticks, null, null, 1);
            }
            if (rows[0].feed.isItemEqual(rows[1].feed)) return null;
            SupplyPlan stock = SupplyPlan.readStock(buf, start, rows[0].forecast, rows[1].forecast);
            if (stock == null) return null;
            MaterialList result = new MaterialList(start, stock, rows[0], rows[1]);
            for (int i = 0; i < 2; i++) {
                result.pocket[i] = buf.readUnsignedShort();
                stock.required[i] = buf.readUnsignedByte();
                if (result.pocket[i] > POCKET_SLOTS * Math.min(64, rows[i].feed.getMaxStackSize())
                    || stock.required[i] < 1
                    || stock.required[i] > 64) return null;
            }
            return buf.isReadable() ? null : result;
        } catch (IndexOutOfBoundsException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
