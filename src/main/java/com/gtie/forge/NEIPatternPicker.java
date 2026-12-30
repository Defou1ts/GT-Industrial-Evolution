package com.gtie.forge;

import static gregtech.api.recipe.RecipeMaps.benderRecipes;
import static gregtech.api.recipe.RecipeMaps.wiremillRecipes;

import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;

import org.lwjgl.input.Keyboard;

import codechicken.nei.guihook.IContainerInputHandler;
import codechicken.nei.guihook.IContainerTooltipHandler;
import codechicken.nei.recipe.GuiRecipe;
import codechicken.nei.recipe.Recipe;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTUtility;
import gregtech.nei.GTNEIDefaultHandler;

/** Only the focused GT recipe in NEI. Never register an overlay on the shared ModularUI container. */
@SideOnly(Side.CLIENT)
final class NEIPatternPicker implements IContainerInputHandler, IContainerTooltipHandler {

    private static RecipeMap<?> supported(GuiContainer gui) {
        if (!(gui instanceof GuiRecipe<?>)) return null;
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        if (player == null || player.getHeldItem() == null
            || player.getHeldItem()
                .getItem() != GtieMod.configurationTool)
            return null;
        Object handler = ((GuiRecipe<?>) gui).getHandler();
        if (!(handler instanceof GTNEIDefaultHandler)) return null;
        RecipeMap<?> map = ((GTNEIDefaultHandler) handler).getRecipeMap();
        return map == benderRecipes || map == wiremillRecipes ? map : null;
    }

    private static PatternChoice resolve(Recipe recipe, boolean mill) {
        List<Recipe.RecipeIngredient> inputs = recipe.getIngredients();
        if (inputs.size() != 2 || recipe.getResults()
            .size() != 1) return null;
        for (int i = 0; i < 2; i++) {
            ItemStack circuit = inputs.get(i)
                .getItemStack();
            if (circuit == null || circuit.hasTagCompound()) continue;
            int selector = circuit.getItemDamage();
            if (selector < 1 || selector > 24 || !circuit.isItemEqual(GTUtility.getIntegratedCircuit(selector)))
                continue;
            return PatternChoice.of(
                mill,
                selector,
                inputs.get(1 - i)
                    .getItemStack(),
                recipe.getResult());
        }
        return null;
    }

    @Override
    public boolean lastKeyTyped(GuiContainer gui, char c, int key) {
        if (key != Keyboard.KEY_P || !GuiScreen.isCtrlKeyDown()
            || GuiScreen.isShiftKeyDown()
            || Keyboard.isKeyDown(Keyboard.KEY_LMENU)
            || Keyboard.isKeyDown(Keyboard.KEY_RMENU)) return false;
        RecipeMap<?> map = supported(gui);
        if (map == null) return false;
        Recipe focused = ((GuiRecipe<?>) gui).getFocusedRecipe();
        if (focused == null) return false;
        PatternChoice choice = resolve(focused, map == wiremillRecipes);
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        PatternView.remember(player, choice);
        player.addChatMessage(
            choice == null ? new ChatComponentTranslation("gtie.pattern.invalid")
                : new ChatComponentTranslation("gtie.pattern.picked", choice.output.getDisplayName(), choice.selector));
        return true;
    }

    @Override
    public Map<String, String> handleHotkeys(GuiContainer gui, int x, int y, Map<String, String> hotkeys) {
        if (supported(gui) != null && ((GuiRecipe<?>) gui).getFocusedRecipe() != null)
            hotkeys.put("Ctrl + P", I18n.format("gtie.pattern.pick"));
        return hotkeys;
    }

    @Override
    public boolean keyTyped(GuiContainer gui, char c, int key) {
        return false;
    }

    @Override
    public void onKeyTyped(GuiContainer gui, char c, int key) {}

    @Override
    public boolean mouseClicked(GuiContainer gui, int x, int y, int button) {
        return false;
    }

    @Override
    public void onMouseClicked(GuiContainer gui, int x, int y, int button) {}

    @Override
    public void onMouseUp(GuiContainer gui, int x, int y, int button) {}

    @Override
    public boolean mouseScrolled(GuiContainer gui, int x, int y, int scroll) {
        return false;
    }

    @Override
    public void onMouseScrolled(GuiContainer gui, int x, int y, int scroll) {}

    @Override
    public void onMouseDragged(GuiContainer gui, int x, int y, int button, long time) {}
}
