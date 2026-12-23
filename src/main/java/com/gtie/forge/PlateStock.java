package com.gtie.forge;

import java.util.function.UnaryOperator;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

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
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.objects.ItemData;
import gregtech.api.recipe.RecipeMaps;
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

    static PatternPage fill(PatternPage page, int start, IGrid grid, BaseMetaTileEntity host, ForgeDirection inputSide,
        StockTargets goals, UnaryOperator<Row> reserve) {
        if (!page.canFindPlates()) return null;
        IStorageGrid storage = grid.getCache(IStorageGrid.class);
        if (storage == null) return null;
        IItemList<IAEItemStack> stock = storage.getItemInventory()
            .getStorageList();
        if (stock == null) return null;
        // Target rows stay in saved order, including blocked and already installed plates. A paid
        // prefix is visible on the next pass. Unfiltered discovery instead skips that prefix.
        int next = goals == null ? start : 0;
        for (Materials material : goals == null ? GregTechAPI.sGeneratedMaterials : selected(goals)) {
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
            Row row = BendingRecipe.preview(host, inputSide, ingot, 1, RecipeMaps.benderRecipes, 128);
            if (!ItemStack.areItemStacksEqual(row.input, ingot) || !ItemStack.areItemStacksEqual(row.output, plate))
                continue;
            Row quoted = reserve.apply(missing ? row.with(State.NO_INGOT, -1) : row);
            if (goals == null && quoted.state == State.CONFLICT) continue;
            page.rows[next++] = quoted;
            if (next == page.rows.length) break;
        }
        while (next < page.rows.length) page.rows[next++] = new Row(null, null, 0, 0, State.EMPTY, -1);
        return page;
    }
}
