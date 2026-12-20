package com.gtie.forge;

import static gregtech.api.enums.MetaTileEntityIDs.CHEST_BUFFER_HV;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.BufferOffer.Row;
import com.gtie.forge.BufferOffer.Selection;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** One approved side extraction from a square's HV buffer into the next square's adjacent inlet. */
final class BufferRoute {

    private final EntityPlayer owner;
    private final FabricationPair source, destination;
    private final BaseMetaTileEntity outlet;
    private final TileEntityChest inlet;
    private final Pos target;
    private final int side;
    private BufferOffer page;
    private boolean spent;

    static BufferRoute bind(EntityPlayer player, Pos pos, TileEntity tile) {
        World world = player.worldObj;
        if (!(tile instanceof BaseMetaTileEntity) || ((BaseMetaTileEntity) tile).getMetaTileID() != CHEST_BUFFER_HV.ID
            || world.isRemote
            || pos.dimension != player.dimension
            || !world.blockExists(pos.x, pos.y, pos.z)
            || world.getTileEntity(pos.x, pos.y, pos.z) != tile) return null;
        FabricationPair source = null, destination = null;
        Pos target = null;
        // Source inlet is diagonal to the clicked output. Only a face neighbour can receive the batch.
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = pos.x + dx, z = pos.z + dz;
                if ((x >> 4) != (pos.x >> 4) || (z >> 4) != (pos.z >> 4) || !world.blockExists(x, pos.y, z)) continue;
                TileEntity candidate = world.getTileEntity(x, pos.y, z);
                if (!(candidate instanceof TileEntityChest)) continue;
                Pos location = new Pos(pos.dimension, x, pos.y, z);
                FabricationPair pair = FabricationPair.bind(player, location, candidate);
                if (pair == null || !pair.section()) continue;
                if (pair.outputsTo(tile)) {
                    if (source != null) return null;
                    source = pair;
                } else if (dx == 0 || dz == 0) {
                    if (destination != null) return null;
                    target = location;
                    destination = pair;
                }
            }
        }
        if (source == null || destination == null) return null;
        return new BufferRoute(player, source, destination, (BaseMetaTileEntity) tile, target);
    }

    private BufferRoute(EntityPlayer owner, FabricationPair source, FabricationPair destination,
        BaseMetaTileEntity outlet, Pos target) {
        this.owner = owner;
        this.source = source;
        this.destination = destination;
        this.outlet = outlet;
        this.target = target;
        inlet = (TileEntityChest) owner.worldObj.getTileEntity(target.x, target.y, target.z);
        side = (target.x < outlet.xCoord ? ForgeDirection.WEST
            : target.x > outlet.xCoord ? ForgeDirection.EAST
                : target.z < outlet.zCoord ? ForgeDirection.NORTH : ForgeDirection.SOUTH).ordinal();
    }

    boolean valid(EntityPlayer player) {
        return !spent && source.valid(player) && destination.valid(player);
    }

    private Row quote(int slot) {
        ItemStack item = outlet.getStackInSlot(slot);
        if (!BendingRecipe.plain(item) || !outlet.canExtractItem(slot, item.copy(), side)) return null;
        // Only the first two occupied slots are usable in the receiving square. Never displace a third material.
        int empty = -1, occupied = 0;
        for (int i = 0; i < inlet.getSizeInventory(); i++) {
            ItemStack material = inlet.getStackInSlot(i);
            if (material == null) {
                if (empty < 0) empty = i;
                continue;
            }
            if (BendingRecipe.plain(material) && material.isItemEqual(item)
                && material.stackSize < Math.min(64, item.getMaxStackSize()))
                return new Row(slot, i, item, material.stackSize);
            if (++occupied == 2) return null;
        }
        return empty < 0 ? null : new Row(slot, empty, item, 0);
    }

    BufferOffer preview() {
        if (!valid(owner)) return null;
        if (page != null) return page;
        BufferOffer offer = new BufferOffer(target);
        for (int slot : outlet.getAccessibleSlotsFromSide(side)) {
            if (slot < 0 || slot >= BufferOffer.SLOTS) continue;
            Row row = quote(slot);
            if (row != null) offer.rows.add(row);
        }
        if (offer.rows.isEmpty()) return null;
        page = offer;
        return offer;
    }

    boolean confirm(Selection selected) {
        if (spent) return false;
        try {
            if (page == null || selected == null || !page.rows.contains(selected.row) || !valid(owner)) return false;
            Row row = selected.row;
            int count = selected.count;
            if (count <= 0 || count > row.limit()) return false;
            boolean accessible = false;
            for (int slot : outlet.getAccessibleSlotsFromSide(side)) if (slot == row.from) accessible = true;
            if (!accessible || !row.same(quote(row.from))) return false;
            ItemStack moved = amount(row.stack, count);
            if (!outlet.canExtractItem(row.from, moved, side) || !inlet.isItemValidForSlot(row.to, moved)) return false;
            spent = true;
            return transfer(row, count);
        } finally {
            spent = true;
        }
    }

    private static ItemStack amount(ItemStack stack, int count) {
        if (count == 0) return null;
        ItemStack result = stack.copy();
        result.stackSize = count;
        return result;
    }

    // Both inventories are concrete, loaded in the same chunk. No item or outstanding job lives on the tool.
    private boolean transfer(Row row, int count) {
        ItemStack remaining = amount(row.stack, row.stack.stackSize - count);
        ItemStack delivered = amount(row.stack, row.stored + count);
        ItemStack before = ItemStack.copyItemStack(inlet.getStackInSlot(row.to));
        boolean complete = false;
        try {
            outlet.setInventorySlotContents(row.from, ItemStack.copyItemStack(remaining));
            inlet.setInventorySlotContents(row.to, delivered.copy());
            outlet.markDirty();
            complete = ItemStack.areItemStacksEqual(outlet.getStackInSlot(row.from), remaining)
                && ItemStack.areItemStacksEqual(inlet.getStackInSlot(row.to), delivered);
            return complete;
        } finally {
            if (!complete) {
                inlet.setInventorySlotContents(row.to, before);
                outlet.setInventorySlotContents(row.from, row.stack.copy());
                outlet.markDirty();
            }
        }
    }
}
