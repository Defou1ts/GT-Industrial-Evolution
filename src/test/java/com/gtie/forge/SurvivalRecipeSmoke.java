package com.gtie.forge;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.gtie.domain.IndustrialNetwork.Snapshot;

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

    void tick(int paid, Snapshot sample) {
        ItemStack input = tile.getStackInSlot(machine.getInputSlot());
        ItemStack output = tile.getStackInSlot(machine.getOutputSlot());
        if (SurvivalPowerSmoke.STALL && paid <= INSERT) {
            checkCharge(paid, input, output, sample);
            return;
        }
        if (paid <= INSERT) {
            check(
                input == null && output == null
                    && !tile.isActive()
                    && tile.getStoredEU() == SurvivalPowerSmoke.MACHINE_EU,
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
        if (SurvivalPowerSmoke.STALL) {
            // One consumed input. GT spends the first charge, waits 100 ticks and retries from zero.
            int firstRun = SurvivalPowerSmoke.MACHINE_EU / COST;
            int retry = elapsed - firstRun - 1;
            boolean paused = retry >= 0 && retry <= 100;
            check((sample.reading != null && sample.reading.energyStall) == paused, "server EU stall at " + elapsed);
            if (elapsed <= firstRun) {
                check(
                    input == null && output == null
                        && machine.mProgresstime == elapsed
                        && tile.getStoredEU() == SurvivalPowerSmoke.MACHINE_EU - elapsed * COST
                        && tile.isActive() == (elapsed > 0),
                    "initial run before EU loss");
                return;
            }
            if (paused) {
                int packets = Math.min(INITIAL / 128, Math.max(0, retry - 20));
                check(
                    input == null && output == null
                        && machine.mProgresstime == retry - 100
                        && machine.mMaxProgresstime == DURATION
                        && machine.isStuttering()
                        && tile.getStoredEU() == packets * 128L,
                    "stalled machine at " + retry);
                if (retry == 10) {
                    Pos pos = new Pos(tile.getWorld().provider.dimensionId, tile.xCoord, tile.yCoord, tile.zCoord);
                    Reading probe = new GtTelemetryAdapter(tile.getWorld(), tile.getOwnerUuid())
                        .diagnose(pos, ForgeDirection.NORTH);
                    check(
                        !tile.isActive() && probe != null && probe.energyStall && probe.storedEU == 0,
                        "hand diagnostic distinguishes a stalled macerator from idle");
                    System.out.println("GTIE PASS: stalled quartz, tool and sensor at 0 EU, MK I running");
                }
                if (retry >= 20 && packets < INITIAL / 128)
                    check(tile.injectEnergyUnits(ForgeDirection.DOWN, 128, 1) == 1, "restore MV power");
                return;
            }
            elapsed = retry - 100;
        }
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

    private void checkCharge(int paid, ItemStack input, ItemStack output, Snapshot sample) {
        boolean loaded = paid > 8;
        long stored = tile.getStoredEU();
        check(
            output == null && !tile.isActive()
                && machine.mMaxProgresstime == 0
                && stored == (paid <= 22 ? 960 : paid == 23 ? 1024 : 1152)
                && (loaded ? ItemStack.areItemStacksEqual(input, new ItemStack(Blocks.quartz_block)) : input == null),
            "precharge stock and balance");
        if (paid == 0) return;
        boolean low = loaded && paid <= 20;
        check(sample.reading.recipeCheckEU == (low ? 1024 : 0) && !sample.reading.energyStall, "recipe check gate");
        if (paid == 8) tile.setInventorySlotContents(machine.getInputSlot(), new ItemStack(Blocks.quartz_block));
        if (paid == 20) {
            Pos pos = new Pos(tile.getWorld().provider.dimensionId, tile.xCoord, tile.yCoord, tile.zCoord);
            GtTelemetryAdapter adapter = new GtTelemetryAdapter(tile.getWorld(), tile.getOwnerUuid());
            Reading probe = adapter.diagnose(pos, ForgeDirection.NORTH);
            check(probe.recipeCheckEU - probe.storedEU == 64, "tool start deficit");
            tile.disableWorking();
            check(adapter.diagnose(pos, ForgeDirection.NORTH).recipeCheckEU == 0, "disabled machine");
            System.out.println("GTIE PASS: loaded MV macerator at 960 EU needs 64 EU before recipe check");
        }
        if (paid >= 22) {
            check(tile.injectEnergyUnits(ForgeDirection.DOWN, paid == 22 ? 64 : 128, 1) == 1, "finish precharge");
            if (paid == INSERT) tile.enableWorking();
        }
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError("GTIE Survival recipe: " + message);
    }
}
