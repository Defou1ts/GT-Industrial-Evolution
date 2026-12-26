package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;

import com.gtie.forge.ApiaryServiceCover.Result;

import forestry.api.apiculture.BeeManager;
import forestry.apiculture.InventoryBeeHousing;
import forestry.apiculture.tiles.TileApiary;
import forestry.core.access.IAccessHandler;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Pinned Forestry 4.11.40. Keep every Forestry type on this side of the optional boundary. */
final class ForestryProducts {

    private ForestryProducts() {}

    static boolean allowed(EntityPlayer player, TileEntity source) {
        if (source.getClass() != TileApiary.class || BeeManager.beeRoot == null) return false;
        TileApiary hive = (TileApiary) source;
        IAccessHandler access = hive.getAccessHandler();
        return access.isOwner(player) && access.allowsAlteration(player)
            && access.allowsPipeConnections()
            && hive.isUseableByPlayer(player);
    }

    static Result collect(BaseMetaTileEntity host, TileEntity source, TileEntityChest chest, int face) {
        TileApiary hive = (TileApiary) source;
        boolean blocked = false;
        for (int slot : hive.getAccessibleSlotsFromSide(face)) {
            if (slot < InventoryBeeHousing.SLOT_PRODUCT_1
                || slot >= InventoryBeeHousing.SLOT_PRODUCT_1 + InventoryBeeHousing.SLOT_PRODUCT_COUNT) continue;
            ItemStack product = hive.getStackInSlot(slot);
            // Offspring can occupy ordinary output slots too. Leave all native bee types in place.
            if (product == null || product.stackSize <= 0
                || product.stackSize > product.getMaxStackSize()
                || BeeManager.beeRoot.isMember(product)
                || !hive.canExtractItem(slot, product, face)) continue;
            int target = destination(chest, product);
            if (target < 0) {
                blocked = true;
                continue;
            }
            ItemStack before = chest.getStackInSlot(target);
            ItemStack after = product.copy();
            if (before != null) after.stackSize += before.stackSize;
            // Exact native tiles only. Commit a whole stack on the server thread with no external inventory callbacks.
            if (!host.decreaseStoredEU(ApiaryServiceCover.COST, false)) return Result.IDLE;
            hive.setInventorySlotContents(slot, null);
            chest.setInventorySlotContents(target, after);
            hive.markDirty();
            chest.markDirty();
            host.markDirty();
            return Result.MOVED;
        }
        return blocked ? Result.FULL : Result.IDLE;
    }

    private static int destination(TileEntityChest chest, ItemStack product) {
        int empty = -1, limit = Math.min(product.getMaxStackSize(), chest.getInventoryStackLimit());
        if (product.stackSize > limit) return -1;
        for (int i = 0; i < chest.getSizeInventory(); i++) {
            if (!chest.isItemValidForSlot(i, product)) continue;
            ItemStack stack = chest.getStackInSlot(i);
            if (stack == null) {
                if (empty < 0) empty = i;
            } else if (StockTargets.matches(product, stack) && stack.stackSize <= limit - product.stackSize) return i;
        }
        return empty;
    }
}
