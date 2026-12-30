package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.item.ItemStack;

import codechicken.nei.api.API;
import codechicken.nei.api.IConfigureNEI;
import codechicken.nei.guihook.GuiContainerManager;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;

/** NEI discovers this entry point on the client. Leave recipe lookup and tier handling to GregTech. */
@SideOnly(Side.CLIENT)
public final class NEIGtieConfig implements IConfigureNEI {

    @Override
    public void loadConfig() {
        NEIPatternPicker picker = new NEIPatternPicker();
        GuiContainerManager.addInputHandler(picker);
        GuiContainerManager.addTooltipHandler(picker);
        API.addSubset(
            "gtie.lv",
            Arrays.asList(
                new ItemStack(GtieMod.dataTransceiver),
                new ItemStack(GtieMod.dataCable),
                new ItemStack(GtieMod.monitoringCover),
                new ItemStack(GtieMod.configurationTool)));
        // The controller belongs to GT's machine item. Match only its assigned metadata.
        API.addSubset(
            "gtie.mv",
            Arrays.asList(
                new ItemStack(GtieMod.controlProcessor),
                GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1),
                new ItemStack(GtieMod.terminal)));
    }

    @Override
    public String getName() {
        return "GregTech: Industrial Evolution";
    }

    @Override
    public String getVersion() {
        return GtieMod.VERSION;
    }
}
