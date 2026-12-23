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
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;

/** Read-only, on demand. Walk GT's fixed material table in ID order, never the contents of an entire ME network. */
final class PlateStock {

    private PlateStock() {}

    static PatternPage fill(PatternPage page, int start, IGrid grid, BaseMetaTileEntity host, ForgeDirection inputSide,
        UnaryOperator<Row> reserve) {
        if (!page.canFindPlates()) return null;
        IStorageGrid storage = grid.getCache(IStorageGrid.class);
        if (storage == null) return null;
        IItemList<IAEItemStack> stock = storage.getItemInventory()
            .getStorageList();
        if (stock == null) return null;
        int next = start;
        for (Materials material : GregTechAPI.sGeneratedMaterials) {
            if (material == null) continue;
            ItemStack ingot = GTOreDictUnificator.get(OrePrefixes.ingot, material, 1);
            if (!BendingRecipe.plain(ingot)) continue;
            IAEItemStack key = AEApi.instance()
                .storage()
                .createItemStack(ingot.copy());
            if (key == null) return null;
            IAEItemStack stored = stock.findPrecise(key);
            if (stored == null || stored.getStackSize() == 0) continue;
            if (stored.getStackSize() < 0 || !StockTargets.matches(ingot, MeStock.item(stored))) return null;
            ItemStack plate = GTOreDictUnificator.get(OrePrefixes.plate, material, 1);
            if (!BendingRecipe.plain(plate)) continue;
            Row row = BendingRecipe.preview(host, inputSide, ingot, 1, RecipeMaps.benderRecipes, 128);
            if (!ItemStack.areItemStacksEqual(row.input, ingot) || !ItemStack.areItemStacksEqual(row.output, plate))
                continue;
            Row quoted = reserve.apply(row);
            if (quoted.state == State.CONFLICT) continue;
            page.rows[next++] = quoted;
            if (next == page.rows.length) break;
        }
        while (next < page.rows.length) page.rows[next++] = new Row(null, null, 0, 0, State.EMPTY, -1);
        return page;
    }
}
