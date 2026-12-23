package com.gtie.forge;

import net.minecraft.item.ItemStack;

import com.gtie.forge.PatternPage.Row;
import com.gtie.forge.PatternPage.State;

import appeng.api.AEApi;
import appeng.api.networking.IGrid;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IItemList;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.objects.ItemData;
import gregtech.api.util.GTOreDictUnificator;

/** Read-only, on demand. Walk the fixed GT table or just the owner's saved targets. Never enumerate the ME network. */
final class PlateStock {

    private PlateStock() {}

    private static Materials[] selected(StockTargets goals) {
        Materials[] result = new Materials[goals.rows.size()];
        for (int i = 0; i < result.length; i++) {
            ItemStack sample = goals.rows.get(i).sample;
            if (!BendingRecipe.plain(sample)) continue;
            ItemData data = GTOreDictUnificator.getAssociation(sample.copy());
            if (data == null || data.mPrefix != OrePrefixes.plate || data.mMaterial == null) continue;
            Materials material = data.mMaterial.mMaterial;
            if (material != null
                && ItemStack.areItemStacksEqual(sample, GTOreDictUnificator.get(OrePrefixes.plate, material, 1)))
                result[i] = material;
        }
        return result;
    }

    interface Placement {

        Row quote(int index, ItemStack ingot, ItemStack plate, boolean missing);
    }

    static PatternPage fill(PatternPage page, int start, IGrid grid, StockTargets goals, PlateWatch watch,
        boolean recent, Placement placement) {
        if (!page.canFindPlates() && !(goals != null && page.canPairGoals())) return null;
        IStorageGrid storage = grid.getCache(IStorageGrid.class);
        if (storage == null) return null;
        IItemList<IAEItemStack> stock = storage.getItemInventory()
            .getStorageList();
        if (stock == null) return null;
        // Target rows stay in saved order, including blocked and already installed plates. A paid
        // prefix is visible on the next pass. Unfiltered discovery instead skips that prefix.
        int next = goals == null ? start : 0;
        Materials[] candidates = goals == null ? GregTechAPI.sGeneratedMaterials : selected(goals);
        for (int id = 0; id < candidates.length; id++) {
            if (watch != null && !watch.accepts(id, recent)) continue;
            Materials material = candidates[id];
            if (material == null) continue;
            ItemStack ingot = GTOreDictUnificator.get(OrePrefixes.ingot, material, 1);
            if (!BendingRecipe.plain(ingot)) continue;
            IAEItemStack key = AEApi.instance()
                .storage()
                .createItemStack(ingot.copy());
            if (key == null) return null;
            IAEItemStack stored = stock.findPrecise(key);
            boolean missing = stored == null || stored.getStackSize() == 0;
            if (missing && goals == null) continue;
            if (!missing && (stored.getStackSize() < 0 || !StockTargets.matches(ingot, MeStock.item(stored))))
                return null;
            ItemStack plate = GTOreDictUnificator.get(OrePrefixes.plate, material, 1);
            if (!BendingRecipe.plain(plate)) continue;
            Row quoted = placement.quote(next, ingot, plate, missing);
            if (quoted == null || goals == null && quoted.state == State.CONFLICT) continue;
            if (goals == null) page.materials[next] = id;
            page.rows[next++] = quoted;
            if (next == page.rows.length) break;
        }
        while (next < page.rows.length) page.rows[next++] = new Row(null, null, 0, 0, State.EMPTY, -1);
        return page;
    }
}
