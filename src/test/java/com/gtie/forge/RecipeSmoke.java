package com.gtie.forge;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;

import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** One real, independently supplied GT assembler per recipe in the disposable server world. */
final class RecipeSmoke {

    private final Job[] jobs;
    private int ticks;

    RecipeSmoke(WorldServer world) {
        // Use concrete LV/MV circuits as well as literal ore keys independent of registration.
        jobs = new Job[] {
            new Job(
                new ItemStack(GtieMod.dataTransceiver, 2),
                30,
                100,
                ItemList.Circuit_BasicElectronic.get(1),
                ore("wireFineCopper", 4),
                ore("plateSteel", 1)),
            new Job(
                new ItemStack(GtieMod.dataCable, 8),
                30,
                80,
                ore("wireGt01Copper", 4),
                ore("plateRubber", 2),
                new ItemStack(GtieMod.dataTransceiver)),
            new Job(
                new ItemStack(GtieMod.monitoringCover),
                30,
                120,
                ItemList.Sensor_LV.get(1),
                new ItemStack(GtieMod.dataTransceiver),
                ore("plateSteel", 2),
                GTUtility.getIntegratedCircuit(11)),
            new Job(
                new ItemStack(GtieMod.configurationTool),
                30,
                160,
                ore("circuitBasic", 1),
                ItemList.Sensor_LV.get(1),
                new ItemStack(GtieMod.dataTransceiver),
                ore("plateSteel", 2),
                GTUtility.getIntegratedCircuit(12)),
            new Job(
                new ItemStack(GtieMod.controlProcessor),
                120,
                200,
                ItemList.Circuit_Integrated_Good.get(2),
                ore("plateAluminium", 2),
                ore("wireFineCopper", 4)),
            new Job(
                GregTechAPI.METATILEENTITIES[29300].getStackForm(1),
                120,
                400,
                ItemList.Hull_MV.get(1),
                new ItemStack(GtieMod.controlProcessor, 2),
                new ItemStack(GtieMod.dataTransceiver, 2),
                ItemList.Sensor_MV.get(1),
                ore("cableGt01Copper", 2)),
            new Job(
                new ItemStack(GtieMod.terminal),
                120,
                200,
                ItemList.Hull_MV.get(1),
                new ItemStack(GtieMod.controlProcessor),
                new ItemStack(GtieMod.dataTransceiver, 2),
                ore("plateGlass", 2)) };
        ChunkCoordinates spawn = world.getSpawnPoint();
        FakePlayer player = FakePlayerFactory.getMinecraft(world);
        for (int i = 0; i < jobs.length; i++) jobs[i].place(world, player, spawn.posX + 2 * i, 144, spawn.posZ);
    }

    private static ItemStack ore(String key, int count) {
        ItemStack stack = GTOreDictUnificator.get(key, count);
        if (stack == null || stack.stackSize != count) throw new AssertionError("Missing ore " + key);
        return stack;
    }

    boolean tick() {
        if (++ticks < 25) return false;
        boolean done = true;
        for (Job job : jobs) done &= job.tick(ticks);
        return done;
    }

    private static final class Job {

        private final ItemStack output;
        private final ItemStack[] inputs;
        private final int eut, duration, voltage;
        private BaseMetaTileEntity tile;
        private MTEBasicMachine machine;
        private long supplied;
        private int start;

        Job(ItemStack output, int eut, int duration, ItemStack... inputs) {
            this.output = output;
            this.eut = eut;
            this.duration = duration;
            this.inputs = inputs;
            voltage = eut == 30 ? 32 : 128;
            GTRecipe recipe = assemblerRecipes.findRecipeQuery()
                .items(inputs)
                .voltage(voltage)
                .find();
            check(recipe != null && recipe.mEnabled && !recipe.mFakeRecipe && !recipe.mHidden, "live recipe");
            check(
                assemblerRecipes.findRecipeQuery()
                    .items(inputs)
                    .findAll()
                    .count() == 1,
                "ambiguous inputs");
            check(recipe.mEUt == eut && recipe.mDuration == duration, "recipe cost");
            check(recipe.mOutputs.length == 1 && ItemStack.areItemStacksEqual(output, recipe.mOutputs[0]), "result");
            check(
                assemblerRecipes.findRecipeQuery()
                    .items(inputs)
                    .voltage(voltage / 4)
                    .find() == null,
                "lower tier");
            for (int i = 0; i < inputs.length; i++) {
                ItemStack[] shortBatch = inputs.clone();
                shortBatch[i] = inputs[i].stackSize <= 1 ? null : inputs[i].copy();
                if (shortBatch[i] != null) shortBatch[i].stackSize--;
                check(
                    assemblerRecipes.findRecipeQuery()
                        .items(shortBatch)
                        .voltage(voltage)
                        .find() == null,
                    "incomplete batch at slot " + i);
            }
        }

        void place(WorldServer world, FakePlayer player, int x, int y, int z) {
            check(world.blockExists(x, y, z) && world.isAirBlock(x, y, z), "loaded air");
            ItemStack block = (voltage == 32 ? ItemList.Machine_LV_Assembler : ItemList.Machine_MV_Assembler).get(1);
            check(
                ((ItemBlock) block.getItem()).placeBlockAt(block, player, world, x, y, z, 1, 0.5F, 0.5F, 0.5F, 0),
                "assembler placement");
            tile = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
            machine = (MTEBasicMachine) tile.getMetaTileEntity();
            check(machine.getRecipeMap() == assemblerRecipes && tile.getInputVoltage() == voltage, "assembler tier");
        }

        boolean tick(int now) {
            if (tile == null) return true;
            check(now <= duration + 60, "timed out");
            // Wait for input faces to initialize, then precharge with 16 native packets.
            if (now == 41) {
                int slot = machine.getInputSlot();
                for (ItemStack input : inputs) {
                    tile.setInventorySlotContents(
                        input.stackSize == 0 ? machine.getCircuitSlot() : slot++,
                        input.copy());
                }
            }
            if (machine.mMaxProgresstime > 0) {
                if (start == 0) start = now;
                check(machine.mMaxProgresstime == duration && machine.mEUt == eut, "running cost");
            }
            ItemStack result = tile.getStackInSlot(machine.getOutputSlot());
            if (result != null) {
                check(start > 0 && now - start == duration, "elapsed ticks");
                check(ItemStack.areItemStacksEqual(output, result), "crafted stack");
                check(supplied - tile.getStoredEU() == (long) eut * duration, "net EU");
                for (int i = 0; i < machine.mInputSlotCount; i++) {
                    check(tile.getStackInSlot(machine.getInputSlot() + i) == null, "leftover input");
                }
                ItemStack last = inputs[inputs.length - 1];
                check(
                    ItemStack.areItemStacksEqual(
                        last.stackSize == 0 ? last : null,
                        tile.getStackInSlot(machine.getCircuitSlot())),
                    "selector changed");
                System.out
                    .println("GTIE PASS: assembler " + output + " at " + eut + " EU/t for " + duration + " ticks");
                tile.setInventorySlotContents(machine.getOutputSlot(), null);
                tile.getWorld()
                    .setBlockToAir(tile.getXCoord(), tile.getYCoord(), tile.getZCoord());
                tile = null;
                return true;
            }
            if (tile.getStoredEU() + voltage <= tile.getEUCapacity()) {
                check(tile.injectEnergyUnits(ForgeDirection.DOWN, voltage, 1) == 1, "EU packet");
                supplied += voltage;
            }
            return false;
        }

        private void check(boolean ok, String reason) {
            if (!ok) throw new AssertionError("GTIE assembler " + output + " " + reason);
        }
    }
}
