package com.gtie.forge;

import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;

/** Server thread only. Storage and patterns belong to the same native AE2 tile and save record. */
final class PatternExchange {

    enum Result {
        REJECTED,
        INSTALLED,
        INSTALLED_BEFORE_INTERRUPT
    }

    private PatternExchange() {}

    static Result install(IInventory storage, IInventory patterns, int slot, ItemStack blank, int expected,
        ItemStack encoded) {
        ItemStack source = storage.getStackInSlot(0);
        if (!StockTargets.matches(blank, source) || source.stackSize != expected
            || expected > source.getMaxStackSize()
            || patterns.getStackInSlot(slot) != null
            || encoded == null
            || encoded.stackSize != 1
            || !patterns.isItemValidForSlot(slot, encoded)) return Result.REJECTED;
        ItemStack before = source.copy();
        ItemStack remainder = expected == 1 ? null : before.copy();
        if (remainder != null) remainder.stackSize--;
        // AppEngInternalInventory writes its backing slot before notifying DualityInterface. A notification
        // can fail even though the write committed. Reconcile the slots instead of retrying either write.
        boolean interrupted = false;
        try {
            storage.setInventorySlotContents(0, ItemStack.copyItemStack(remainder));
            if (ItemStack.areItemStacksEqual(storage.getStackInSlot(0), remainder)
                && patterns.getStackInSlot(slot) == null) patterns.setInventorySlotContents(slot, encoded.copy());
        } catch (RuntimeException failure) {
            interrupted = true;
        } finally {
            if (!ItemStack.areItemStacksEqual(patterns.getStackInSlot(slot), encoded)
                && ItemStack.areItemStacksEqual(storage.getStackInSlot(0), remainder))
                storage.setInventorySlotContents(0, before);
        }
        if (!ItemStack.areItemStacksEqual(patterns.getStackInSlot(slot), encoded)
            || !ItemStack.areItemStacksEqual(storage.getStackInSlot(0), remainder)) return Result.REJECTED;
        return interrupted ? Result.INSTALLED_BEFORE_INTERRUPT : Result.INSTALLED;
    }
}
