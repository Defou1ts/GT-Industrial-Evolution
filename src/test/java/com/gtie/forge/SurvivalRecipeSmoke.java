package com.gtie.forge;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;

/** The same MV quartz recipe as TelemetrySmoke, without loading BetterQuesting in the Survival client. */
final class SurvivalRecipeSmoke {

    static final int INITIAL = 4096, COST = 16, DURATION = 196, FINAL = INITIAL - COST * DURATION;
    private static final int INSERT = 24;
    private final BaseMetaTileEntity tile;
    private final MTEBasicMachine machine;
    private final ItemStack dust = GTOreDictUnificator.get(OrePrefixes.dust, Materials.NetherQuartz, 4);
    private int start;

    SurvivalRecipeSmoke(BaseMetaTileEntity tile) {
        this.tile = tile;
        machine = (MTEBasicMachine) tile.getMetaTileEntity();
        check(machine.getRecipeMap() == RecipeMaps.maceratorRecipes && dust != null, "MV macerator and quartz dust");
    }

    void tick(int paid) {
        ItemStack input = tile.getStackInSlot(machine.getInputSlot());
        ItemStack output = tile.getStackInSlot(machine.getOutputSlot());
        if (paid <= INSERT) {
            check(
                input == null && output == null && !tile.isActive() && tile.getStoredEU() == INITIAL,
                "empty precharged machine");
            if (paid == INSERT)
                tile.setInventorySlotContents(machine.getInputSlot(), new ItemStack(Blocks.quartz_block));
            return;
        }
        if (start == 0) {
            check(machine.mMaxProgresstime == DURATION && machine.mEUt == COST, "quartz recipe start");
            start = paid;
        }
        int elapsed = paid - start;
        check(
            input == null && tile.getStoredEU() == INITIAL - Math.min(elapsed, DURATION) * COST,
            "consumed block and per-tick recipe balance");
        // GT marks the machine active on the last debit, then clears the flag on the following tick.
        check(tile.isActive() == (elapsed > 0 && elapsed <= DURATION), "machine activity at " + elapsed);
        if (elapsed < DURATION) {
            check(
                output == null && machine.mProgresstime == elapsed
                    && machine.mMaxProgresstime == DURATION
                    && machine.mEUt == COST,
                "progress at " + elapsed);
        } else {
            check(
                ItemStack.areItemStacksEqual(dust, output) && machine.mProgresstime == 0
                    && machine.mMaxProgresstime == 0,
                "four dusts and cleared progress");
            if (elapsed == DURATION) System.out.println(
                "GTIE Survival: one quartz block -> four Nether Quartz dusts, 196 ticks at 16 EU/t, 960 EU left");
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError("GTIE Survival recipe: " + message);
    }
}
