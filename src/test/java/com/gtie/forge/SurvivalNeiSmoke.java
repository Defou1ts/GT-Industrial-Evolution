package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.check;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiInventory;
import net.minecraft.item.ItemStack;

import codechicken.nei.ItemList;
import codechicken.nei.LayoutManager;
import codechicken.nei.SearchField;
import codechicken.nei.api.ItemFilter;
import codechicken.nei.recipe.GuiCraftingRecipe;
import gregtech.api.GregTechAPI;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTUtility;
import gregtech.nei.GTNEIDefaultHandler;
import gregtech.nei.GTNEIDefaultHandler.CachedDefaultRecipe;
import gregtech.nei.GTNEIDefaultHandler.FixedPositionedStack;

/** Search the NEI item panel and open the normal output pages before using the supplied network kit. */
final class SurvivalNeiSmoke {

    private static final int[] BATCH = { 2, 8, 1, 1, 1, 1, 1 };
    private static final int[] TICKS = { 100, 80, 120, 160, 200, 400, 200 };
    private static final int[][] INPUTS = { { 1, 4, 1 }, { 4, 2, 1 }, { 1, 1, 2, 0 }, { 1, 1, 1, 2, 0 }, { 2, 2, 4 },
        { 1, 2, 2, 1, 2 }, { 1, 1, 2, 2 } };
    private final ItemStack[] found = new ItemStack[BATCH.length];
    private int ticks, index;
    private GuiInventory inventory;

    boolean beforePlacement(Minecraft mc) {
        if (index == found.length) return false;
        if (inventory == null) {
            if (mc.currentScreen != null) return true;
            inventory = new GuiInventory(mc.thePlayer);
            mc.displayGuiScreen(inventory);
            return true;
        }
        if (!ItemList.loadFinished) return true;
        if (++ticks == 20) LayoutManager.searchField.setText("%gtie");
        if (ticks < 40) return true;
        if (mc.currentScreen == inventory) {
            if (index == 0) {
                // Filtering runs in the background. Wait for NEI to display the results.
                if (LayoutManager.itemPanel.getGrid()
                    .size() != found.length && ticks < 140) return true;
                search();
            }
            check(GuiCraftingRecipe.openRecipeGui("item", found[index]), "no NEI recipe " + index);
            ticks = 30;
            return true;
        }
        check(mc.currentScreen instanceof GuiCraftingRecipe, "missing NEI screen");
        verify((GuiCraftingRecipe) mc.currentScreen, found[index], index);
        if (++index == found.length) mc.thePlayer.closeScreen();
        else mc.displayGuiScreen(inventory);
        return true;
    }

    private void search() {
        ItemStack[] outputs = { new ItemStack(GtieMod.dataTransceiver), new ItemStack(GtieMod.dataCable),
            new ItemStack(GtieMod.monitoringCover), new ItemStack(GtieMod.configurationTool),
            new ItemStack(GtieMod.controlProcessor), GregTechAPI.METATILEENTITIES[29300].getStackForm(1),
            new ItemStack(GtieMod.terminal) };
        ItemFilter lv = SearchField.getFilter("%gtie.lv"), mv = SearchField.getFilter("%gtie.mv");
        check(
            LayoutManager.itemPanel.getGrid()
                .size() == found.length,
            "NEI %gtie result count");
        for (ItemStack item : LayoutManager.itemPanel.getGrid()
            .getItems()) {
            boolean low = lv.matches(item), medium = mv.matches(item);
            int i = 0;
            while (i < outputs.length && !outputs[i].isItemEqual(item)) i++;
            check(
                i < outputs.length && found[i] == null && low != medium && low == (i < 4),
                "unexpected NEI match " + item);
            found[i] = item;
        }
        for (ItemStack item : found) check(item != null, "missing NEI subset item");
        System.out.println("GTIE PASS: NEI %gtie 7, %gtie.lv 4, %gtie.mv 3");
    }

    private static void verify(GuiCraftingRecipe gui, ItemStack item, int index) {
        check(gui.getHandler() instanceof GTNEIDefaultHandler, "NEI handler " + gui.getHandlerName());
        GTNEIDefaultHandler handler = (GTNEIDefaultHandler) gui.getHandler();
        check(
            handler.getRecipeMap() == RecipeMaps.assemblerRecipes && handler.numRecipes() == 1
                && gui.getRecipeIndices()
                    .contains(0),
            "visible GT Assembler recipe " + item);
        CachedDefaultRecipe page = (CachedDefaultRecipe) handler.arecipes.get(0);
        int eut = index < 4 ? 30 : 120;
        check(
            page.mRecipe.mEUt == eut && page.mRecipe.mDuration == TICKS[index]
                && page.mOutputs.size() == 1
                && page.mOutputs.get(0)
                    .contains(item)
                && ((FixedPositionedStack) page.mOutputs.get(0)).realStackSize == BATCH[index],
            "NEI output and power " + item);
        check(page.mInputs.size() == INPUTS[index].length, "NEI input count " + item);
        for (int i = 0; i < page.mInputs.size(); i++) {
            FixedPositionedStack input = (FixedPositionedStack) page.mInputs.get(i);
            int count = INPUTS[index][i];
            check(
                input.contains(page.mRecipe.mInputs[i]) && input.realStackSize == count
                    && input.isNotConsumed() == (count == 0),
                "NEI ingredient " + i + " for " + item);
            if (count == 0) check(
                input.item.isItemEqual(GTUtility.getIntegratedCircuit(index == 2 ? 11 : 12)),
                "NEI selector " + item);
        }
        System.out.println(
            "GTIE PASS: NEI recipe " + index
                + " "
                + item.getDisplayName()
                + " x"
                + BATCH[index]
                + " "
                + eut
                + " EU/t "
                + TICKS[index]
                + " t");
    }
}
