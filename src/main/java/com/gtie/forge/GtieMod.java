package com.gtie.forge;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;

import org.apache.logging.log4j.LogManager;

import com.gtie.domain.TelemetryScheduler;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.GregTechAPI;

@Mod(
    modid = GtieMod.ID,
    name = "GregTech: Industrial Evolution",
    version = "0.1.0-prealpha.4",
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:gregtech")
public final class GtieMod {

    public static final String ID = "gtie";
    public static Item dataTransceiver, controlProcessor, configurationTool, monitoringCover;
    public static Block dataCable;
    static final TelemetryScheduler TELEMETRY = new TelemetryScheduler();

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) TELEMETRY.beginTick();
        else TELEMETRY.finishTick();
    }

    @Mod.EventHandler
    public void stopped(FMLServerStoppedEvent event) {
        TELEMETRY.clear();
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        dataTransceiver = registerItem("data_transceiver", new Item().setTextureName("minecraft:repeater"));
        controlProcessor = registerItem("control_processor", new Item().setTextureName("minecraft:comparator"));
        configurationTool = registerItem(
            "configuration_tool",
            new ConfigurationTool().setTextureName("minecraft:compass")
                .setMaxStackSize(1));
        monitoringCover = registerItem("monitoring_cover", new MonitoringCoverItem().setTextureName("minecraft:clock"));
        dataCable = new DataCable().setBlockName("gtie.data_cable")
            .setBlockTextureName("minecraft:iron_block")
            .setHardness(3.0F)
            .setResistance(10.0F)
            .setCreativeTab(CreativeTabs.tabRedstone);
        GameRegistry.registerBlock(dataCable, "data_cable");
        GameRegistry.registerTileEntity(DataCableTile.class, "gtie:data_cable");
        event.getModLog()
            .info("GTIE prealpha.4: diagnostic tool and data cable tile registered; no survival recipes");
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        FMLCommonHandler.instance()
            .bus()
            .register(this);
        MonitoringCover.register(new ItemStack(monitoringCover));
        LogManager.getLogger(ID)
            .info("Registered gtie:monitoring_cover on {}", event.getSide());
        MTEIndustrialController controller = new MTEIndustrialController();
        if (GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID] != controller || controller.getStackForm(1)
            .getItemDamage() != MTEIndustrialController.ID) {
            throw new IllegalStateException("GTIE controller registration mismatch");
        }
        LogManager.getLogger(ID)
            .info(
                "Registered {} at GT MTE ID {} (tier {}, {})",
                controller.getMetaName(),
                MTEIndustrialController.ID,
                controller.mTier,
                event.getSide());
    }

    private static Item registerItem(String name, Item item) {
        item.setUnlocalizedName("gtie." + name)
            .setCreativeTab(CreativeTabs.tabMisc);
        GameRegistry.registerItem(item, name);
        if (item instanceof ServerInteractionItem) MinecraftForge.EVENT_BUS.register(item);
        return item;
    }

    private static final class DataCable extends Block {

        private DataCable() {
            super(Material.iron);
            setHarvestLevel("pickaxe", 1);
        }

        @Override
        public boolean hasTileEntity(int metadata) {
            return true;
        }

        @Override
        public TileEntity createTileEntity(World world, int metadata) {
            return new DataCableTile();
        }

        @Override
        public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
            if (world.isRemote || !(placer instanceof EntityPlayer)) return;
            DataCableTile tile = DataCableTile.loadedAt(world, x, y, z);
            if (tile != null) tile.initialize(placer.getUniqueID());
        }
    }
}
