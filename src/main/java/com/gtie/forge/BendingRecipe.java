package com.gtie.forge;

import static gregtech.api.util.GTRecipeConstants.COMPRESSION_TIER;
import static gregtech.api.util.GTRecipeConstants.EXPLODE;
import static gregtech.api.util.GTRecipeConstants.ON_FIRE;

import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.forge.PatternPage.Row;
import com.gtie.forge.PatternPage.State;

import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;
import gregtech.api.util.OverclockCalculator;

/** One exact consumable and the reusable selector installed in the native machine. */
final class BendingRecipe {

    private BendingRecipe() {}

    static int selector(MTEBasicMachine machine) {
        ItemStack circuit = machine.getStackInSlot(machine.getCircuitSlot());
        if (circuit == null || circuit.hasTagCompound()) return -1;
        int number = circuit.getItemDamage();
        return number >= 1 && number <= 24 && circuit.isItemEqual(GTUtility.getIntegratedCircuit(number)) ? number : -1;
    }

    static boolean plain(ItemStack stack) {
        return stack != null && stack.getItem() != null
            && !stack.hasTagCompound()
            && stack.getItemDamage() >= 0
            && stack.getItemDamage() < 32767
            && stack.stackSize > 0
            && stack.stackSize <= 64
            && stack.stackSize <= stack.getMaxStackSize();
    }

    static Row preview(BaseMetaTileEntity host, ForgeDirection face, ItemStack sample, int selector, RecipeMap<?> map,
        int voltage) {
        return quote(host, face, sample, selector, map, voltage, false);
    }

    // Architect only reads the registered operation. It neither probes insertion nor promises a usable port.
    static Row process(BaseMetaTileEntity host, ItemStack sample, int selector, RecipeMap<?> map, int voltage) {
        return quote(host, null, sample, selector, map, voltage, true);
    }

    private static Row quote(BaseMetaTileEntity host, ForgeDirection face, ItemStack sample, int selector,
        RecipeMap<?> map, int voltage, boolean survey) {
        if (sample == null || sample.getItem() == GtieMod.configurationTool)
            return new Row(null, null, 0, 0, State.EMPTY, -1);
        Row rejected = new Row(null, null, 0, 0, State.UNSUPPORTED, -1);
        if (!plain(sample)) return rejected;
        ItemStack input = sample.copy();
        input.stackSize = input.getMaxStackSize();
        ItemStack circuit = GTUtility.getIntegratedCircuit(selector);
        GTRecipe recipe = map.findRecipeQuery()
            .items(input, circuit)
            .voltage(voltage)
            .find();
        if (recipe == null
            || survey && (recipe.isNBTSensitive || recipe.mNeedsEmptyOutput
                || recipe.getMetadataStorage() == null
                || !recipe.getMetadataStorage()
                    .getEntries()
                    .isEmpty())
            || !recipe.mEnabled
            || recipe.mFakeRecipe
            || recipe.mHidden
            || recipe.mSpecialItems != null
            || recipe.mSpecialValue != 0
            || recipe.getMetadataOrDefault(EXPLODE, false)
            || recipe.getMetadataOrDefault(ON_FIRE, false)
            || recipe.getMetadataOrDefault(COMPRESSION_TIER, 0) > 0
            || recipe.mDuration <= 0
            || recipe.mEUt <= 0
            || recipe.mEUt > voltage
            || recipe.mInputs.length != 2
            || recipe.mOutputs.length != 1
            || recipe.mFluidInputs.length != 0
            || recipe.mFluidOutputs.length != 0
            || !plain(recipe.mOutputs[0])
            || recipe.getOutputChance(0) != 10000) return rejected;
        int index = recipe.mInputs[0].stackSize == 0 ? 1 : 0;
        ItemStack fixed = recipe.mInputs[1 - index];
        if (fixed.stackSize != 0 || !fixed.isItemEqual(circuit)
            || fixed.hasTagCompound()
            || !plain(recipe.mInputs[index])
            || !recipe.mInputs[index].isItemEqual(sample)
            || recipe.getInputChance(index) != 10000) return rejected;
        input.stackSize = recipe.mInputs[index].stackSize;
        MTEBasicMachine machine = (MTEBasicMachine) host.getMetaTileEntity();
        if (!survey && !host.canInsertItem(machine.getInputSlot(), input.copy(), face.ordinal())) return rejected;
        OverclockCalculator cost = machine.getOverclockDescriber()
            .createCalculator(
                new OverclockCalculator().setRecipeEUt(recipe.mEUt)
                    .setDuration(recipe.mDuration),
                recipe)
            .calculate();
        if (cost.getConsumption() < 1 || cost.getConsumption() > voltage || cost.getDuration() <= 0) return rejected;
        return new Row(
            input,
            recipe.mOutputs[0].copy(),
            (int) cost.getConsumption(),
            cost.getDuration(),
            State.READY,
            -1);
    }
}
