package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.FabricationPlan.Lane;

/** A snapshot of ingredients for two different recipes. No inlet slots, pending load or order command. */
final class MaterialList {

    // Outside the preset mode range. Only used in the opening payload.
    static final int TAG = 154;
    private static final int POCKET_SLOTS = 36;
    final Pos inlet;
    final SupplyPlan stock;
    final Lane[] recipes;
    final int[] pocket = new int[2];

    // Only the server fills this array. Keep exact slot balances out of the display packet.
    private final ItemStack[] carried = new ItemStack[POCKET_SLOTS];
    boolean deposit;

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
            int lane = stack.isItemEqual(bend.feed) ? 0 : 1;
            if (lane == 1 && !stack.isItemEqual(wire.feed)) continue;
            result.pocket[lane] += stack.stackSize;
            result.carried[slot] = stack.copy();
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

    boolean shared() {
        return recipes[0].feed.isItemEqual(recipes[1].feed);
    }

    // Quantities belong to machines. A common material occupies just the first inlet and pocket entry.
    private int inletAmount(int i) {
        if (!shared()) return quantity(i);
        return i == 0 ? total() : 0;
    }

    int bring(int i) {
        return Math.max(0, inletAmount(i) - pocket[i]);
    }

    boolean exceedsStack() {
        for (int i = 0; i < 2; i++) {
            Lane recipe = recipes[i];
            if (inletAmount(i) > Math.min(64, recipe.feed.getMaxStackSize())
                || cycles(i) * recipe.forecast.stackSize > Math.min(64, recipe.forecast.getMaxStackSize())) return true;
        }
        return false;
    }

    long energy(int i) {
        return (long) cycles(i) * recipes[i].rate * recipes[i].ticks;
    }

    int total() {
        return quantity(0) + quantity(1);
    }

    boolean complete() {
        return total() > 0 && !exceedsStack() && bring(0) == 0 && bring(1) == 0;
    }

    private ItemStack input(int i) {
        if (inletAmount(i) == 0) return null;
        ItemStack stack = recipes[i].feed.copy();
        stack.stackSize = inletAmount(i);
        return stack;
    }

    boolean fits(FabricationPair source) {
        if (!complete()) return false;
        if (shared()) {
            FabricationPlan pair = source.sharedRefill(input(0));
            if (pair == null) return false;
            for (int i = 0; i < 2; i++) if (!recipes[i].same(pair.lanes[i].withCycles(1))) return false;
            FabricationPlan load = stock.order(pair);
            return load != null && load.inputs() == total();
        }
        FabricationPlan quote = cycles(0) == 0 ? source.delivery(1, 1, input(1))
            : cycles(1) == 0 ? source.delivery(0, 0, input(0)) : source.pairedDelivery(0, 1, input(0), input(1));
        if (quote == null) return false;
        for (int i = 0; i < 2; i++) {
            if (cycles(i) == 0) continue;
            Lane actual = quote.lanes[i];
            if (actual.cycles != cycles(i) || !recipes[i].same(actual.withCycles(1))) return false;
        }
        return true;
    }

    boolean matches(MaterialList live) {
        if (!deposit || live == null || !live.deposit || !stock.same(live.stock) || !inlet.equals(live.inlet))
            return false;
        for (int i = 0; i < 2; i++) if (!recipes[i].same(live.recipes[i])) return false;
        for (int slot = 0; slot < POCKET_SLOTS; slot++)
            if (!ItemStack.areItemStacksEqual(carried[slot], live.carried[slot])) return false;
        return true;
    }

    // Called only with the freshly verified server snapshot. Debits precede both credits.
    boolean move(IInventory bag, IInventory chest) {
        if (!deposit || !complete()) return false;
        List<BufferRoute.Change> changes = new ArrayList<>();
        int[] left = { inletAmount(0), inletAmount(1) };
        // Use main inventory before hotbar. Never touch the cursor, tools or tagged items.
        for (int n = 0; n < POCKET_SLOTS; n++) {
            int slot = (n + 9) % POCKET_SLOTS;
            ItemStack stack = carried[slot];
            if (stack == null) continue;
            if (!ItemStack.areItemStacksEqual(stack, bag.getStackInSlot(slot))) return false;
            int i = stack.isItemEqual(recipes[0].feed) ? 0 : 1;
            if (left[i] == 0) continue;
            ItemStack rest = stack.copy();
            int take = Math.min(rest.stackSize, left[i]);
            rest.stackSize -= take;
            left[i] -= take;
            changes.add(new BufferRoute.Change(bag, slot, rest.stackSize == 0 ? null : rest));
        }
        for (int i = 0; i < 2; i++) {
            if (left[i] != 0 || chest.getStackInSlot(i) != null) return false;
            ItemStack stack = input(i);
            if (stack == null) continue;
            if (stack.stackSize > chest.getInventoryStackLimit() || !chest.isItemValidForSlot(i, stack)) return false;
            changes.add(new BufferRoute.Change(chest, i, stack));
        }
        return BufferRoute.applyChanges(() -> {
            bag.markDirty();
            chest.markDirty();
        }, changes.toArray(new BufferRoute.Change[0]));
    }

    void write(PacketBuffer buf) {
        buf.writeByte(TAG)
            .writeBoolean(deposit)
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
            int enabled = buf.readUnsignedByte();
            if (enabled > 1) return null;
            Pos start = new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt());
            Lane[] rows = new Lane[2];
            for (int i = 0; i < 2; i++) {
                ItemStack feed = PatternPage.readStack(buf), product = PatternPage.readStack(buf);
                int rate = buf.readInt(), ticks = buf.readInt();
                if (!BendingRecipe.plain(feed) || !BendingRecipe.plain(product) || rate < 1 || rate > 512 || ticks < 1)
                    return null;
                rows[i] = new Lane(0, feed, product, rate, ticks, null, null, 1);
            }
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
            if (result.shared() && result.pocket[1] != 0) return null;
            result.deposit = enabled == 1;
            if (result.deposit && !result.complete()) return null;
            return buf.isReadable() ? null : result;
        } catch (IndexOutOfBoundsException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
