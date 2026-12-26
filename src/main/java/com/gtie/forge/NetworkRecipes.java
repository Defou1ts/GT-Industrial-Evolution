package com.gtie.forge;

import static gregtech.api.enums.TierEU.RECIPE_LV;
import static gregtech.api.enums.TierEU.RECIPE_MV;
import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;

import net.minecraft.item.ItemStack;

import cpw.mods.fml.common.Loader;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;

/** GDD 1.0 section 16. Resolve ingredients after GT postload on both logical sides. */
final class NetworkRecipes {

    private NetworkRecipes() {}

    static void register() {
        assemble(
            new ItemStack(GtieMod.dataTransceiver, 2),
            RECIPE_LV,
            100,
            ore(OrePrefixes.circuit, Materials.LV, 1),
            ore(OrePrefixes.wireFine, Materials.Copper, 4),
            ore(OrePrefixes.plate, Materials.Steel, 1));
        assemble(
            new ItemStack(GtieMod.dataCable, 8),
            RECIPE_LV,
            80,
            ore(OrePrefixes.wireGt01, Materials.Copper, 4),
            ore(OrePrefixes.plate, Materials.Rubber, 2),
            new ItemStack(GtieMod.dataTransceiver));

        // The cover's consumables are a subset of the tool's. Distinguish them with GT's zero-size selectors.
        assemble(
            new ItemStack(GtieMod.monitoringCover),
            RECIPE_LV,
            120,
            ItemList.Sensor_LV.get(1),
            new ItemStack(GtieMod.dataTransceiver),
            ore(OrePrefixes.plate, Materials.Steel, 2),
            GTUtility.getIntegratedCircuit(11));
        assemble(
            new ItemStack(GtieMod.configurationTool),
            RECIPE_LV,
            160,
            ore(OrePrefixes.circuit, Materials.LV, 1),
            ItemList.Sensor_LV.get(1),
            new ItemStack(GtieMod.dataTransceiver),
            ore(OrePrefixes.plate, Materials.Steel, 2),
            GTUtility.getIntegratedCircuit(12));

        assemble(
            new ItemStack(GtieMod.controlProcessor),
            RECIPE_MV,
            200,
            ore(OrePrefixes.circuit, Materials.MV, 2),
            ore(OrePrefixes.plate, Materials.Aluminium, 2),
            ore(OrePrefixes.wireFine, Materials.Copper, 4));
        assemble(
            GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1),
            RECIPE_MV,
            400,
            ItemList.Hull_MV.get(1),
            new ItemStack(GtieMod.controlProcessor, 2),
            new ItemStack(GtieMod.dataTransceiver, 2),
            ItemList.Sensor_MV.get(1),
            ore(OrePrefixes.cableGt01, Materials.Copper, 2));
        assemble(
            new ItemStack(GtieMod.terminal),
            RECIPE_MV,
            200,
            ItemList.Hull_MV.get(1),
            new ItemStack(GtieMod.controlProcessor),
            new ItemStack(GtieMod.dataTransceiver, 2),
            ore(OrePrefixes.plate, Materials.Glass, 2));
        if (Loader.isModLoaded("Forestry")) assemble(
            new ItemStack(GtieMod.apiaryService),
            RECIPE_MV,
            200,
            ItemList.Conveyor_Module_MV.get(1),
            ItemList.Sensor_MV.get(1),
            new ItemStack(GtieMod.controlProcessor),
            ore(OrePrefixes.plate, Materials.Aluminium, 2),
            GTUtility.getIntegratedCircuit(13));
    }

    private static ItemStack ore(OrePrefixes prefix, Materials material, int count) {
        ItemStack stack = GTOreDictUnificator.get(prefix, material, count);
        if (GTUtility.isStackInvalid(stack) || stack.stackSize != count) {
            throw new IllegalStateException("Missing GTIE ingredient " + prefix.get(material));
        }
        return stack;
    }

    private static void assemble(ItemStack output, long eut, int ticks, ItemStack... inputs) {
        // The GT builder can trim a missing trailing input. Never register a cheaper fallback.
        for (ItemStack input : inputs) {
            if (GTUtility.isStackInvalid(input)) throw new IllegalStateException("Missing input for " + output);
        }
        if (GTValues.RA.stdBuilder()
            .itemInputs(inputs)
            .itemOutputs(output)
            .duration(ticks)
            .eut(eut)
            .addTo(assemblerRecipes)
            .size() != 1) {
            throw new IllegalStateException("GT rejected assembler recipe for " + output);
        }
    }
}
