package com.gtie.forge;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.registry.GameRegistry;

/** Initial registration slice. No controller energy or cover simulation yet. */
@Mod(
    modid = GtieMod.ID,
    name = "GregTech: Industrial Evolution",
    version = "0.1.0-prealpha.4",
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:gregtech")
public final class GtieMod {

    public static final String ID = "gtie";
    public static Item dataTransceiver, controlProcessor, configurationTool;
    public static Block dataCable;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        dataTransceiver = registerItem("data_transceiver", new Item().setTextureName("minecraft:repeater"));
        controlProcessor = registerItem("control_processor", new Item().setTextureName("minecraft:comparator"));
        configurationTool = registerItem(
            "configuration_tool",
            new ConfigurationTool().setTextureName("minecraft:compass")
                .setMaxStackSize(1));
        dataCable = new DataCable().setBlockName("gtie.data_cable")
            .setBlockTextureName("minecraft:iron_block")
            .setHardness(3.0F)
            .setResistance(10.0F)
            .setCreativeTab(CreativeTabs.tabRedstone);
        GameRegistry.registerBlock(dataCable, "data_cable");
        event.getModLog()
            .info("GTIE prealpha.4: diagnostic tool and passive cable registered; no survival recipes");
    }

    private static Item registerItem(String name, Item item) {
        item.setUnlocalizedName("gtie." + name)
            .setCreativeTab(CreativeTabs.tabMisc);
        GameRegistry.registerItem(item, name);
        return item;
    }

    private static final class DataCable extends Block {

        private DataCable() {
            super(Material.iron);
            setHarvestLevel("pickaxe", 1);
        }
    }
}
