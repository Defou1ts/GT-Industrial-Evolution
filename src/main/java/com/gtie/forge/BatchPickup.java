package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.ItemStack;

import com.gtie.forge.BufferRoute.Change;

/** One reviewed withdrawal from the last two-product load. Only quantities and readiness leave the server. */
final class BatchPickup {

    final int[] counts;
    final boolean ready;
    private final List<Change> changes;
    Exchange exchange;

    static final class Exchange {

        final MaterialList refill;
        private final BatchPickup transfer;

        Exchange(MaterialList refill, BatchPickup transfer) {
            this.refill = refill;
            this.transfer = transfer;
        }

        boolean move(Exchange live) {
            return transfer != null && live != null && refill.matches(live.refill) && transfer.move(live.transfer);
        }
    }

    boolean showExchange(MaterialList list) {
        MaterialList refill = list.afterPickup(counts);
        if (refill == null) return false;
        exchange = new Exchange(refill, null);
        return true;
    }

    private BatchPickup(int[] counts, boolean ready, List<Change> changes) {
        this.counts = counts.clone();
        this.ready = ready;
        this.changes = changes;
    }

    int total() {
        return counts[0] + counts[1];
    }

    // A whole batch was made for two shortages. Only the last cycle of each can exceed its goal.
    int[] withoutSurplus(SupplyPlan stock) {
        int[] exact = counts.clone();
        for (int i = 0; i < 2; i++) {
            int extra = stock.buffered[i] + stock.held[i] - stock.required[i];
            if (extra < 0 || extra >= counts[i]) return null;
            exact[i] -= extra;
        }
        return exact[0] + exact[1] < total() ? exact : null;
    }

    BatchPickup exactDisplay(SupplyPlan stock, boolean available) {
        int[] exact = withoutSurplus(stock);
        return exact == null ? null : new BatchPickup(exact, available, null);
    }

    static BatchPickup display(MaterialList list, int[] counts, boolean ready) {
        for (int i = 0; i < 2; i++) {
            ItemStack product = list.recipes[i].forecast;
            int extra = list.stock.buffered[i] + list.stock.held[i] - list.stock.required[i];
            if (counts[i] < 1 || counts[i] > Math.min(64, product.getMaxStackSize())
                || counts[i] > list.stock.buffered[i]
                || counts[i] % product.stackSize != 0
                || extra < 0
                || extra >= product.stackSize) return null;
        }
        return new BatchPickup(counts, ready, null);
    }

    // Reserve bag space for both products together. No armor, cursor, tagged stacks or hidden slots.
    static BatchPickup plan(MaterialList list, int[] counts, ISidedInventory buffer, int side, IInventory bag) {
        return plan(list, counts, buffer, side, bag, null, null);
    }

    static BatchPickup plan(MaterialList list, int[] counts, ISidedInventory buffer, int side, IInventory bag,
        MaterialList refill, IInventory chest) {
        if (counts.length != 2 || buffer == bag
            || buffer == chest
            || bag.getSizeInventory() < 36
            || list.recipes[0].forecast.isItemEqual(list.recipes[1].forecast)) return null;
        List<Change> changes = new ArrayList<>();
        ItemStack[] goods = new ItemStack[2];
        boolean[] exposed = new boolean[BufferOffer.SLOTS];
        for (int slot : buffer.getAccessibleSlotsFromSide(side))
            if (slot >= 0 && slot < exposed.length) exposed[slot] = true;
        for (int i = 0; i < 2; i++) {
            int left = counts[i];
            if (left < 1 || left > list.stock.buffered[i]
                || left > Math.min(64, list.recipes[i].forecast.getMaxStackSize())) return null;
            for (int slot = 0; slot < exposed.length && left > 0; slot++) {
                ItemStack stack = buffer.getStackInSlot(slot);
                if (!BendingRecipe.plain(stack) || !stack.isItemEqual(list.recipes[i].forecast)) continue;
                if (!exposed[slot] || !buffer.canExtractItem(slot, stack.copy(), side)) return null;
                int take = Math.min(left, stack.stackSize);
                goods[i] = stack;
                changes.add(new Change(buffer, slot, amount(stack, stack.stackSize - take)));
                left -= take;
            }
            if (left != 0 || goods[i] == null) return null;
        }
        // Apply the planned debits to a virtual bag. A newly empty slot receives its final value once.
        Change[] debits = new Change[36];
        List<Change> credits = new ArrayList<>();
        if (refill != null) {
            if (chest == null) return null;
            List<Change> raw = refill.stage(bag, chest, true);
            if (raw == null) return null;
            for (Change change : raw) {
                if (change.inventory == bag) debits[change.slot] = change;
                else credits.add(change);
            }
        }
        boolean[] reserved = new boolean[36];
        for (int i = 0; i < 2; i++) {
            int left = counts[i];
            int limit = Math.min(64, Math.min(bag.getInventoryStackLimit(), goods[i].getMaxStackSize()));
            // Merge first, then prefer empty main inventory slots over the hotbar.
            for (int pass = 0; pass < 2 && left > 0; pass++) {
                for (int n = 0; n < reserved.length && left > 0; n++) {
                    int slot = (n + 9) % reserved.length;
                    if (reserved[slot]) continue;
                    ItemStack old = debits[slot] == null ? bag.getStackInSlot(slot) : debits[slot].after;
                    if (pass == 0 ? !BendingRecipe.plain(old) || !goods[i].isItemEqual(old) : old != null) continue;
                    int held = old == null ? 0 : old.stackSize;
                    int add = Math.min(left, limit - held);
                    if (add <= 0) continue;
                    ItemStack next = amount(goods[i], held + add);
                    if (!bag.isItemValidForSlot(slot, next)) continue;
                    changes.add(new Change(bag, slot, next));
                    left -= add;
                    reserved[slot] = true;
                }
            }
            if (left != 0) return new BatchPickup(counts, false, null);
        }
        for (Change debit : debits) if (debit != null && !reserved[debit.slot]) changes.add(debit);
        changes.addAll(credits);
        return new BatchPickup(counts, true, changes);
    }

    private static ItemStack amount(ItemStack stack, int count) {
        if (count == 0) return null;
        ItemStack copy = stack.copy();
        copy.stackSize = count;
        return copy;
    }

    boolean move(BatchPickup live) {
        if (live == null || live.changes == null || changes == null || changes.size() != live.changes.size())
            return false;
        for (int i = 0; i < changes.size(); i++) {
            Change a = changes.get(i), b = live.changes.get(i);
            if (a.inventory != b.inventory || a.slot != b.slot
                || !ItemStack.areItemStacksEqual(a.before, b.inventory.getStackInSlot(b.slot))
                || !ItemStack.areItemStacksEqual(a.before, b.before)
                || !ItemStack.areItemStacksEqual(a.after, b.after)) return false;
        }
        List<IInventory> touched = new ArrayList<>(3);
        for (Change change : changes) if (!touched.contains(change.inventory)) touched.add(change.inventory);
        return BufferRoute.applyChanges(
            () -> { for (IInventory inventory : touched) inventory.markDirty(); },
            live.changes.toArray(new Change[0]));
    }
}
