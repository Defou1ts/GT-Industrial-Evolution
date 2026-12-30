package com.gtie.forge;

import static forestry.apiculture.InventoryBeeHousing.SLOT_DRONE;
import static forestry.apiculture.InventoryBeeHousing.SLOT_PRODUCT_1;
import static forestry.apiculture.InventoryBeeHousing.SLOT_PRODUCT_COUNT;
import static forestry.apiculture.InventoryBeeHousing.SLOT_QUEEN;

import java.lang.ref.WeakReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

import forestry.api.apiculture.BeeManager;
import forestry.api.apiculture.EnumBeeType;
import forestry.api.apiculture.IBee;
import forestry.apiculture.tiles.TileApiary;
import forestry.core.errors.EnumErrorCode;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** An opt-in local order for this player session and this housing only. No specimen is held by the cover. */
final class ForestryCycle {

    private final WeakReference<EntityPlayer> owner;
    private final WeakReference<TileEntity> housing;
    private final ItemStack princess, drone;
    private final int floor;
    private String last;

    private ForestryCycle(EntityPlayer player, TileEntity hive, ItemStack princess, ItemStack drone) {
        owner = new WeakReference<>(player);
        housing = new WeakReference<>(hive);
        this.princess = princess;
        this.drone = drone;
        floor = reserve(player, 9);
    }

    static ForestryCycle select(EntityPlayer player, TileEntity hive) {
        ItemStack[] slots = player.inventory.mainInventory;
        ItemStack princess = sample(slots[0], EnumBeeType.PRINCESS);
        ItemStack drone = sample(slots[1], EnumBeeType.DRONE);
        if (princess == null || drone == null
            || !princess.getTagCompound()
                .getCompoundTag("Genome")
                .equals(
                    drone.getTagCompound()
                        .getCompoundTag("Genome")))
            return null;
        ForestryCycle cycle = new ForestryCycle(player, hive, princess, drone);
        return cycle.floor > 0 ? cycle : null;
    }

    private static ItemStack sample(ItemStack stack, EnumBeeType type) {
        if (BeeManager.beeRoot.getType(stack) != type || !stack.hasTagCompound()
            || stack.stackSize <= 0
            || stack.stackSize > stack.getMaxStackSize()
            || type == EnumBeeType.PRINCESS && stack.stackSize != 1) return null;
        // Forestry can fall back to a default genome. Require a lossless native round trip instead.
        try {
            IBee bee = BeeManager.beeRoot.getMember(stack.copy());
            if (bee == null || bee.getMate() != null
                || !bee.isAlive()
                || !StockTargets.matches(BeeManager.beeRoot.getMemberStack(bee, type.ordinal()), stack)) return null;
            return key(stack);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    // Keep both alleles of every trait, natural status and health. Never rewrite the real item's history.
    private static ItemStack key(ItemStack stack) {
        ItemStack copy = stack.copy();
        NBTTagCompound tag = copy.getTagCompound();
        tag.removeTag("GEN");
        tag.removeTag("IsAnalyzed");
        return copy;
    }

    private static boolean matches(ItemStack sample, ItemStack item) {
        return item != null && item.getItem() == sample.getItem()
            && item.hasTagCompound()
            && item.stackSize > 0
            && item.stackSize <= item.getMaxStackSize()
            && StockTargets.matches(sample, key(item));
    }

    // Only the owner's carried spares count. Outputs, frames, chests and predictions never satisfy the floor.
    private int reserve(EntityPlayer player, int limit) {
        int count = 0;
        for (int i = 0; i < limit; i++) {
            ItemStack held = player.inventory.mainInventory[i];
            if (held != null && held.stackSize == 1 && matches(princess, held)) count++;
        }
        return count;
    }

    boolean current(EntityPlayer player, TileEntity hive) {
        return owner.get() == player && housing.get() == hive;
    }

    void announce(EntityPlayer player) {
        ServerInteractionItem.tell(player, "gtie.apiary.armed", floor);
    }

    void report(EntityPlayer player, String key, Object... args) {
        if (!key.equals(last)) ServerInteractionItem.tell(player, "gtie.apiary." + key, args);
        last = key;
    }

    void restart(EntityPlayer player, BaseMetaTileEntity host, TileEntity source, int face) {
        if (!current(player, source)) return;
        TileApiary hive = (TileApiary) source;
        if (hive.getErrorLogic()
            .contains(EnumErrorCode.NO_SPACE_INVENTORY)) {
            report(player, "outputs");
            return;
        }
        if (hive.getStackInSlot(SLOT_QUEEN) != null || hive.getStackInSlot(SLOT_DRONE) != null) {
            if (BeeManager.beeRoot.getType(hive.getStackInSlot(SLOT_QUEEN)) == EnumBeeType.QUEEN) {
                if (hive.getErrorLogic()
                    .hasErrors()) report(player, "forestry");
                else last = null;
            } else if (!"started".equals(last) || !matches(princess, hive.getStackInSlot(SLOT_QUEEN))
                || !matches(drone, hive.getStackInSlot(SLOT_DRONE))) report(player, "occupied");
            return;
        }
        int p = -1, d = -1;
        boolean queenSlot = false, droneSlot = false;
        for (int slot : hive.getAccessibleSlotsFromSide(face)) {
            if (slot == SLOT_QUEEN) queenSlot = true;
            if (slot == SLOT_DRONE) droneSlot = true;
            if (slot < SLOT_PRODUCT_1 || slot >= SLOT_PRODUCT_1 + SLOT_PRODUCT_COUNT) continue;
            ItemStack item = hive.getStackInSlot(slot);
            if (item == null || !hive.canExtractItem(slot, item, face)) continue;
            if (p < 0 && item.stackSize == 1 && matches(princess, item)) p = slot;
            if (d < 0 && matches(drone, item)) d = slot;
        }
        if (p < 0 || d < 0) {
            report(player, p < 0 ? "princess" : "drone");
            return;
        }
        if (!queenSlot || !droneSlot
            || !hive.canInsertItem(SLOT_QUEEN, hive.getStackInSlot(p), face)
            || !hive.canInsertItem(SLOT_DRONE, hive.getStackInSlot(d), face)) {
            report(player, "blocked");
            return;
        }
        int protectedCount = reserve(player, player.inventory.mainInventory.length);
        if (protectedCount < floor) {
            report(player, "reserve", protectedCount, floor);
            return;
        }
        report(player, transfer(hive, p, d, host) ? "started" : "power");
    }

    // The pinned InventoryPlain setters are plain array writes. No callback, external inventory or tick
    // between withdrawal and insertion. Keep the original stacks untouched until the last fallible step.
    private static boolean transfer(TileApiary hive, int p, int d, BaseMetaTileEntity host) {
        ItemStack princess = hive.getStackInSlot(p), drones = hive.getStackInSlot(d);
        ItemStack one = drones.copy();
        one.stackSize = 1;
        ItemStack rest = drones.copy();
        rest.stackSize--;
        boolean paid = false;
        try {
            hive.setInventorySlotContents(p, null);
            hive.setInventorySlotContents(d, rest.stackSize == 0 ? null : rest);
            hive.setInventorySlotContents(SLOT_QUEEN, princess);
            hive.setInventorySlotContents(SLOT_DRONE, one);
            paid = host.decreaseStoredEU(ApiaryServiceCover.COST, false);
        } finally {
            if (!paid) {
                hive.setInventorySlotContents(SLOT_QUEEN, null);
                hive.setInventorySlotContents(SLOT_DRONE, null);
                hive.setInventorySlotContents(p, princess);
                hive.setInventorySlotContents(d, drones);
            }
        }
        if (paid) {
            hive.markDirty();
            host.markDirty();
        }
        return paid;
    }
}
