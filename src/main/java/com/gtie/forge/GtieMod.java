package com.gtie.forge;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.world.BlockEvent;

import org.apache.logging.log4j.LogManager;

import com.cleanroommc.modularui.factory.GuiManager;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.TelemetryScheduler;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;

@Mod(
    modid = GtieMod.ID,
    name = "GregTech: Industrial Evolution",
    version = GtieMod.VERSION,
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:gregtech;required-after:modularui2;after:betterquesting;after:bq_standard")
public final class GtieMod {

    public static final String ID = "gtie";
    static final String VERSION = "0.1.0-prealpha.4";
    public static Item dataTransceiver, controlProcessor, configurationTool, monitoringCover;
    public static Block dataCable, terminal;
    static final TelemetryScheduler TELEMETRY = new TelemetryScheduler();

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) TELEMETRY.beginTick();
        else TELEMETRY.finishTick();
    }

    // In 1.7.10 a failed harvest still removes the tile and its network declaration.
    // Cancel before tool wear and leave successful harvests (including drops) entirely to Forge and GT.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void protectNetworkBlock(BlockEvent.BreakEvent event) {
        boolean machine = event.block == GregTechAPI.sBlockMachines;
        if (!machine && event.block != dataCable && event.block != terminal) return;
        EntityPlayer player = event.getPlayer();
        if (!(player instanceof EntityPlayerMP) || player instanceof FakePlayer
            || event.world.isRemote
            || player.worldObj != event.world
            || ((EntityPlayerMP) player).theItemInWorldManager.getGameType() != WorldSettings.GameType.SURVIVAL) return;
        String hint = "gtie.harvest.pickaxe";
        if (machine) {
            if (!event.world.blockExists(event.x, event.y, event.z)) return;
            TileEntity tile = event.world.getTileEntity(event.x, event.y, event.z);
            if (!(tile instanceof BaseMetaTileEntity)) return;
            BaseMetaTileEntity host = (BaseMetaTileEntity) tile;
            if (host.getMetaTileEntity() instanceof MTEIndustrialController) {
                hint = "gtie.harvest.wrench";
            } else {
                if (!player.getUniqueID()
                    .equals(host.getOwnerUuid()) || !GtTelemetryAdapter.hasMonitoringCover(host)) return;
                hint = "gtie.harvest.monitor";
            }
        }
        if (event.block.canHarvestBlock(player, event.blockMetadata)) return;
        event.setCanceled(true);
        player.addChatComponentMessage(new ChatComponentTranslation(hint));
    }

    @Mod.EventHandler
    public void stopped(FMLServerStoppedEvent event) {
        TELEMETRY.clear();
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        dataTransceiver = registerItem("data_transceiver", new Item());
        controlProcessor = registerItem("control_processor", new Item());
        configurationTool = registerItem("configuration_tool", new ConfigurationTool().setMaxStackSize(1));
        monitoringCover = registerItem("monitoring_cover", new MonitoringCoverItem());
        dataCable = new NetworkBlock(false).setBlockName("gtie.data_cable")
            .setBlockTextureName(ID + ":data_cable")
            .setHardness(3.0F)
            .setResistance(10.0F)
            .setCreativeTab(CreativeTabs.tabRedstone);
        GameRegistry.registerBlock(dataCable, "data_cable");
        GameRegistry.registerTileEntity(DataCableTile.class, "gtie:data_cable");
        terminal = new NetworkBlock(true).setBlockName("gtie.industrial_terminal")
            .setBlockTextureName(ID + ":industrial_terminal")
            .setHardness(3.0F)
            .setResistance(10.0F)
            .setCreativeTab(CreativeTabs.tabRedstone);
        GameRegistry.registerBlock(terminal, "industrial_terminal");
        GameRegistry.registerTileEntity(TerminalTile.class, "gtie:industrial_terminal");
        event.getModLog()
            .info("Registered gtie:industrial_terminal on {}", event.getSide());
    }

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        NetworkRecipes.register();
        if (Loader.isModLoaded("betterquesting") && Loader.isModLoaded("bq_standard")) {
            NetworkQuestTask.register();
            AssemblerRetrievals retrievals = new AssemblerRetrievals();
            FMLCommonHandler.instance()
                .bus()
                .register(retrievals);
            MinecraftForge.EVENT_BUS.register(retrievals);
        }
        LogManager.getLogger(ID)
            .info("Registered seven GTIE assembler recipes on {}", event.getSide());
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        MinecraftForge.EVENT_BUS.register(new NetworkSavedData.Saver());
        MinecraftForge.EVENT_BUS.register(this);
        FMLCommonHandler.instance()
            .bus()
            .register(this);
        GuiManager.registerFactory(TerminalUI.INSTANCE);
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
            .setTextureName(ID + ":" + name)
            .setCreativeTab(CreativeTabs.tabMisc);
        GameRegistry.registerItem(item, name);
        if (item instanceof ServerInteractionItem) MinecraftForge.EVENT_BUS.register(item);
        return item;
    }

    private static final class NetworkBlock extends Block {

        private final boolean screen;
        @SideOnly(Side.CLIENT)
        private IIcon vent;

        private NetworkBlock(boolean screen) {
            super(Material.iron);
            this.screen = screen;
            setHarvestLevel("pickaxe", 1);
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void registerBlockIcons(IIconRegister icons) {
            super.registerBlockIcons(icons);
            if (screen) vent = icons.registerIcon(ID + ":terminal_vent");
        }

        @Override
        @SideOnly(Side.CLIENT)
        public IIcon getIcon(int side, int meta) {
            return screen && (side == 0 || side == 1) ? vent : blockIcon;
        }

        @Override
        public boolean hasTileEntity(int metadata) {
            return true;
        }

        @Override
        public TileEntity createTileEntity(World world, int metadata) {
            return screen ? new TerminalTile() : new DataCableTile();
        }

        @Override
        public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX,
            float hitY, float hitZ) {
            if (!screen || player.isSneaking()
                || (player.getHeldItem() != null && player.getHeldItem()
                    .getItem() == configurationTool))
                return false;
            if (!world.isRemote && player instanceof EntityPlayerMP) {
                TerminalTile tile = (TerminalTile) NetworkTile.loadedAt(world, x, y, z, Kind.TERMINAL);
                TerminalUI.INSTANCE.open((EntityPlayerMP) player, tile);
            }
            return true;
        }

        @Override
        public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase placer, ItemStack stack) {
            if (world.isRemote || !(placer instanceof EntityPlayer)) return;
            NetworkTile tile = NetworkTile.loadedAt(world, x, y, z, screen ? Kind.TERMINAL : Kind.CABLE);
            if (tile != null) tile.initialize(placer.getUniqueID());
        }
    }
}
