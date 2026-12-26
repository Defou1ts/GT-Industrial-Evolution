package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntityChest;

import com.gtie.forge.FabricationPlan.Lane;

import gregtech.api.enums.OrePrefixes;
import gregtech.api.objects.ItemData;
import gregtech.api.util.GTOreDictUnificator;

/** Recheck installed recipes for direct inputs and for upstream production of a saved pair. */
final class PresetRefill {

    private PresetRefill() {}

    // No source buffer or GT material substitution. The saved stacks define exact quantities and variants.
    static MaterialList local(FabricationPair section, EntityPlayer owner, TileEntityChest inlet) {
        FabricationPlan saved = section.presetInputs();
        if (saved == null) return null;
        if (saved.lanes[0].feed.isItemEqual(saved.lanes[1].feed)
            && saved.lanes[0].forecast.isItemEqual(saved.lanes[1].forecast)) return null;
        SupplyPlan demand = new SupplyPlan(saved.pos);
        for (int i = 0; i < 2; i++) demand.required[i] = saved.lanes[i].forecast.stackSize;
        MaterialList list = MaterialList
            .count(owner, saved.pos, demand, saved.lanes[0].withCycles(1), saved.lanes[1].withCycles(1));
        for (int slot = 0; slot < inlet.getSizeInventory(); slot++) {
            ItemStack stack = inlet.getStackInSlot(slot);
            if (stack != null && !list.includeInlet(slot, stack)) return null;
        }
        FabricationPlan load = list.localLoad(section);
        if (load == null || !saved.lanes[0].same(load.lanes[0]) || !saved.lanes[1].same(load.lanes[1])) return null;
        list.verifiedLoad = load;
        boolean funded = list.transferCount() == 0;
        if (funded && !section.preferRefill) return null;
        list.deposit = owner.inventory.getItemStack() == null && (funded || list.complete());
        list.offerBatches(section);
        return list.batchLimit < list.firstDeposit() ? null : list;
    }

    // Both slots already have recipes. Keep the real feed variants, assignment and any surplus.
    static MaterialList shortage(FabricationPair producer, EntityPlayer owner, TileEntityChest inlet,
        FabricationPlan route) {
        if (route.single >= 0 || route.shared() || route.supply.order(route) != null) return null;
        MaterialList list = MaterialList
            .count(owner, route.pos, route.supply, route.lanes[0].withCycles(1), route.lanes[1].withCycles(1));
        for (int slot = 0; slot < inlet.getSizeInventory(); slot++) {
            ItemStack stack = inlet.getStackInSlot(slot);
            if (stack != null && !list.includeInlet(slot, stack)) return null;
        }
        if (list.staged(0) == 0 || list.staged(1) == 0 || list.transferCount() == 0) return null;
        list.fromPreset = true;
        list.deposit = owner.inventory.getItemStack() == null && list.fits(producer);
        return list;
    }

    private static ItemStack ingot(ItemStack product) {
        ItemData data = GTOreDictUnificator.getAssociation(product.copy());
        if (data == null || data.mMaterial == null
            || data.mMaterial.mMaterial == null
            || data.mPrefix != OrePrefixes.plate && data.mPrefix != OrePrefixes.wireGt01) return null;
        return GTOreDictUnificator.get(OrePrefixes.ingot, data.mMaterial.mMaterial, 1);
    }

    static MaterialList quote(FabricationPair producer, EntityPlayer owner, TileEntityChest inlet, BufferRoute route,
        FabricationPlan saved) {
        int slot = -1;
        for (int i = 0; i < inlet.getSizeInventory(); i++) {
            if (inlet.getStackInSlot(i) == null) continue;
            if (slot >= 0) return null;
            slot = i;
        }
        ItemStack first = saved.lanes[0].feed, second = saved.lanes[1].feed;
        ItemStack a = ingot(first), b = ingot(second);
        if (!BendingRecipe.plain(a) || !BendingRecipe.plain(b)) return null;
        // Probe one ingot per machine. A shared stack needs both ingots in one slot, even for the dry run.
        boolean shared = a.isItemEqual(b);
        FabricationPlan common = null;
        if (shared) {
            ItemStack both = a.copy();
            both.stackSize = 2;
            common = producer.sharedDelivery(Math.max(0, slot), both);
            if (common == null) return null;
        }
        for (int i = 0; i < 2; i++) {
            FabricationPlan sample = shared ? common : producer.pairedDelivery(0, 1, i == 0 ? a : b, i == 0 ? b : a);
            if (sample == null) continue;
            Lane bend = sample.lanes[0].withCycles(1), wire = sample.lanes[1].withCycles(1);
            ItemStack plate = i == 0 ? first : second, cable = i == 0 ? second : first;
            if (!bend.forecast.isItemEqual(plate) || !wire.forecast.isItemEqual(cable)) continue;
            SupplyPlan stock = route.materials(plate, cable);
            if (stock == null) return null;
            stock.required[0] = plate.stackSize;
            stock.required[1] = cable.stackSize;
            if (stock.required[0] + stock.required[1] - stock.held[0] - stock.held[1] > 64) return null;
            MaterialList list = MaterialList.count(owner, sample.pos, stock, bend, wire);
            if (slot >= 0) {
                if (!list.includeInlet(slot, inlet.getStackInSlot(slot))) return null;
                if (!shared) {
                    int free = slot == 0 ? 1 : 0;
                    if (!list.restoreEmptySlot(list.staged(0) > 0 ? slot : free, list.staged(1) > 0 ? slot : free))
                        return null;
                }
            }
            stock.processing = new StageWork(saved, i != 0);
            list.fromPreset = true;
            // The lid still loads the funded pair. Only the side offers to extend it.
            boolean extend = list.transferCount() == 0;
            if (extend
                && (!producer.preferRefill || !shared || !list.needsPair() || list.estimate(list.firstGroup()) == null))
                return null;
            list.deposit = owner.inventory.getItemStack() == null && (extend || list.fits(producer));
            list.offerProduction(producer);
            if (extend && list.batchLimit == 1) list.deposit = false;
            return list;
        }
        return null;
    }
}
