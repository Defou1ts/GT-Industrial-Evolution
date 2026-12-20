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

    private boolean emptyInlet() {
        for (int i = 0; i < inlet.getSizeInventory(); i++) if (inlet.getStackInSlot(i) != null) return false;
        return true;
    }

    BufferOffer preview() {
        if (!valid(owner)) return null;
        if (page != null) return page;
        BufferOffer offer = new BufferOffer(target, emptyInlet());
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
        boolean allowed = valid(owner);
        spent = true;
        if (!allowed || page == null || selected == null || !page.accepts(selected)) return false;
        Move first = prepare(selected.row, selected.count, selected.row.to);
        if (first == null) return false;
        if (selected.second == null) return transfer(first);
        if (page.emptyInlet != emptyInlet()) return false;
        Move second = prepare(selected.second, selected.extra, page.secondSlot(selected.row, selected.second));
        return second != null && transfer(first, second);
    }

    private Move prepare(Row row, int count, int targetSlot) {
        boolean accessible = false;
        for (int slot : outlet.getAccessibleSlotsFromSide(side)) if (slot == row.from) accessible = true;
        if (!accessible || !row.same(quote(row.from))) return null;
        ItemStack moved = amount(row.stack, count);
        if (!outlet.canExtractItem(row.from, moved, side) || !inlet.isItemValidForSlot(targetSlot, moved)) return null;
        return new Move(row, count, targetSlot);
    }

    private static ItemStack amount(ItemStack stack, int count) {
        if (count == 0) return null;
        ItemStack result = stack.copy();
        result.stackSize = count;
        return result;
    }

    private final class Move {

        final Row row;
        final int to;
        final ItemStack remaining, delivered, before;

        Move(Row row, int count, int to) {
            this.row = row;
            this.to = to;
            remaining = amount(row.stack, row.stack.stackSize - count);
            delivered = amount(row.stack, row.stored + count);
            before = ItemStack.copyItemStack(inlet.getStackInSlot(to));
        }

        boolean matches() {
            return ItemStack.areItemStacksEqual(outlet.getStackInSlot(row.from), remaining)
                && ItemStack.areItemStacksEqual(inlet.getStackInSlot(to), delivered);
        }
    }

    // Disjoint slots in two concrete inventories in one loaded chunk. Validate all writes before committing either.
    private boolean transfer(Move... moves) {
        boolean complete = false;
        try {
            for (Move move : moves) {
                outlet.setInventorySlotContents(move.row.from, ItemStack.copyItemStack(move.remaining));
                inlet.setInventorySlotContents(move.to, move.delivered.copy());
            }
            outlet.markDirty();
            for (Move move : moves) if (!move.matches()) return false;
            complete = true;
            return true;
        } finally {
            if (!complete) {
                for (Move move : moves) {
                    inlet.setInventorySlotContents(move.to, move.before);
                    outlet.setInventorySlotContents(move.row.from, move.row.stack.copy());
                }
                outlet.markDirty();
            }
        }
    }
}
