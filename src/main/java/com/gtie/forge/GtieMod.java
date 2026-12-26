package com.gtie.forge;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IIcon;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.Constants;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.BlockEvent;

import org.apache.logging.log4j.LogManager;

import com.cleanroommc.modularui.factory.GuiManager;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.TelemetryScheduler;
import com.gtie.forge.NetworkSavedData.EditStatus;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;
import cpw.mods.fml.common.eventhandler.Event.Result;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTUtility;

@Mod(
    modid = GtieMod.ID,
    name = "GregTech: Industrial Evolution",
    version = GtieMod.VERSION,
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:gregtech;required-after:modularui2;after:betterquesting;after:bq_standard")
public final class GtieMod {

    public static final String ID = "gtie";
    static final String VERSION = "0.1.0-prealpha.4";
    public static Item dataTransceiver, controlProcessor, configurationTool, monitoringCover, apiaryService;
    public static Block dataCable, terminal;
    static final TelemetryScheduler TELEMETRY = new TelemetryScheduler();
    private final Map<EntityPlayer, HarvestWarning> harvestWarnings = new WeakHashMap<>();

    @SubscribeEvent
    public void serverTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) TELEMETRY.beginTick();
        else {
            TELEMETRY.finishTick();
            StockUI.INSTANCE.finishTick();
            SurveyUI.INSTANCE.finishTick();
            PatternUI.INSTANCE.finishTick();
            BathUI.INSTANCE.finishTick();
            FabricationUI.INSTANCE.finishTick();
            BufferRouteUI.INSTANCE.finishTick();
            MvLineMeter.finishTick();
        }
    }

    // GT packs covers on a standing break and can detach them on a sneaking break.
    // Requiring a change of stance allows both choices without a held mining key confirming itself.
    private static final class HarvestWarning {

        private final WeakReference<IMetaTileEntity> target;
        private final String risk;
        private final boolean sneaking;
        private final long tick;

        HarvestWarning(IMetaTileEntity target, String risk, boolean sneaking, long tick) {
            this.target = new WeakReference<>(target);
            this.risk = risk;
            this.sneaking = sneaking;
            this.tick = tick;
        }

        boolean matches(IMetaTileEntity machine, String currentRisk, long now) {
            return target.get() == machine && risk.equals(currentRisk) && now >= tick && now - tick <= 200;
        }
    }

    private void protectContents(BlockEvent.BreakEvent event, EntityPlayer player, BaseMetaTileEntity host,
        HarvestWarning previous) {
        if (!player.getUniqueID()
            .equals(host.getOwnerUuid())) return;
        IMetaTileEntity machine = host.getMetaTileEntity();
        boolean controller = machine instanceof MTEIndustrialController;
        if (!controller && !(machine instanceof MTEBasicMachine)) return;
        // GT retains the pending output during an energy stall even at zero EU and negative progress.
        boolean pending = !controller && host.getMaxProgress() > 0;
        long stored = host.getStoredEU();
        if (stored <= 0 && !pending && !(controller && ((MTEIndustrialController) machine).hasSavedLinks())) return;
        String risk = controller ? "gtie.harvest.controller" : pending ? "gtie.harvest.recipe" : "gtie.harvest.charge";
        long now = event.world.getTotalWorldTime();
        boolean sneaking = player.isSneaking();
        if (previous != null && previous.matches(machine, risk, now)) {
            if (sneaking != previous.sneaking) return;
            event.setCanceled(true);
            harvestWarnings.put(player, previous);
            return;
        }
        event.setCanceled(true);
        harvestWarnings.put(player, new HarvestWarning(machine, risk, sneaking, now));
        player.addChatComponentMessage(
            new ChatComponentTranslation(risk, stored).appendText(" ")
                .appendSibling(new ChatComponentTranslation(sneaking ? "gtie.harvest.stand" : "gtie.harvest.sneak")));
    }

    private static boolean survival(EntityPlayer player, World world) {
        return player instanceof EntityPlayerMP && !(player instanceof FakePlayer)
            && world != null
            && !world.isRemote
            && player.worldObj == world
            && ((EntityPlayerMP) player).theItemInWorldManager.getGameType() == WorldSettings.GameType.SURVIVAL;
    }

    private static String removalWarning(EditStatus status) {
        return status == EditStatus.UNREADABLE ? "gtie.harvest.unreadable" : "gtie.harvest.unsaved";
    }

    // GT packs the installed covers into the machine drop. Inspect only CoverRegistry's stack IDs,
    // without constructing covers or unpacking their data before GT actually places the machine.
    static boolean packedMonitor(NBTTagCompound tag, int monitorId) {
        if (tag == null || !tag.hasKey(GTValues.NBT.COVERS)) return false;
        NBTTagList covers = tag.getTagList(GTValues.NBT.COVERS, Constants.NBT.TAG_COMPOUND);
        // More entries than physical faces cannot be a normal drop. Fail closed on an unreadable world.
        if (covers.tagCount() > ForgeDirection.VALID_DIRECTIONS.length) return true;
        for (int i = 0; i < covers.tagCount(); i++) {
            if (covers.getCompoundTagAt(i)
                .getInteger("id") == monitorId) return true;
        }
        return false;
    }

    // Survival harvest is locked while the registry is unreadable. Avoid trapping a new block there.
    // ItemInWorldManager checks useItem before ItemBlock placement, independently of block activation.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void protectPlacement(PlayerInteractEvent event) {
        EntityPlayer player = event.entityPlayer;
        if (event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK || event.useItem == Result.DENY
            || !survival(player, event.world)) return;
        ItemStack stack = player.getHeldItem();
        if (stack == null) return;
        Item item = stack.getItem();
        if (item != Item.getItemFromBlock(dataCable) && item != Item.getItemFromBlock(terminal)
            && !(item == Item.getItemFromBlock(GregTechAPI.sBlockMachines)
                && (stack.getItemDamage() == MTEIndustrialController.ID
                    || packedMonitor(stack.getTagCompound(), GTUtility.itemToInt(monitoringCover, 0)))))
            return;
        if (NetworkSavedData.editStatus(event.world, player.getUniqueID()) != EditStatus.UNREADABLE) return;
        event.useItem = Result.DENY;
        player.addChatComponentMessage(new ChatComponentTranslation("gtie.place.unreadable"));
    }

    // GT charges the crowbar before onCoverRemoval. Intercept the server interaction before that point.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void protectMonitoringCover(PlayerInteractEvent event) {
        EntityPlayer player = event.entityPlayer;
        if (event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK || !survival(player, event.world)
            || !player.isSneaking()
            || event.face < 0
            || event.face > 5
            || !GTUtility.isStackInList(player.getHeldItem(), GregTechAPI.sCrowbarList)) return;
        Pos pos = new Pos(player.dimension, event.x, event.y, event.z);
        IGregTechTileEntity machine = GtTelemetryAdapter.ownedMachine(event.world, pos, player.getUniqueID());
        if (!(machine instanceof BaseMetaTileEntity)) return;
        BaseMetaTileEntity host = (BaseMetaTileEntity) machine;
        ForgeDirection side = ForgeDirection.getOrientation(event.face);
        // Forge only supplies the clicked face. On a bare face GT's wrench grid can target another side.
        if (host.hasCoverAtSide(side) ? !(host.getCoverAtSide(side) instanceof MonitoringCover)
            : !GtTelemetryAdapter.hasMonitoringCover(host)) return;
        EditStatus status = NetworkSavedData.editStatus(event.world, player.getUniqueID());
        if (status == EditStatus.READY) return;
        event.setCanceled(true);
        harvestWarnings.remove(player);
        host.issueTileUpdate(); // Undo the client's predicted detach using GT's own description packet.
        player.addChatComponentMessage(new ChatComponentTranslation(removalWarning(status)));
    }

    // Cancel before tool wear and leave successful harvests (including drops) entirely to Forge and GT.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void protectNetworkBlock(BlockEvent.BreakEvent event) {
        boolean machine = event.block == GregTechAPI.sBlockMachines;
        if (!machine && event.block != dataCable && event.block != terminal) return;
        EntityPlayer player = event.getPlayer();
        if (!survival(player, event.world)) return;
        HarvestWarning previous = harvestWarnings.remove(player);
        BaseMetaTileEntity host = null;
        String hint = "gtie.harvest.pickaxe";
        if (machine) {
            if (!event.world.blockExists(event.x, event.y, event.z)) return;
            TileEntity tile = event.world.getTileEntity(event.x, event.y, event.z);
            if (!(tile instanceof BaseMetaTileEntity)) return;
            host = (BaseMetaTileEntity) tile;
            if (host.getMetaTileEntity() instanceof MTEIndustrialController) {
                hint = "gtie.harvest.wrench";
            } else {
                if (!player.getUniqueID()
                    .equals(host.getOwnerUuid()) || !GtTelemetryAdapter.hasMonitoringCover(host)) return;
                hint = "gtie.harvest.monitor";
            }
        }
        if (event.block.canHarvestBlock(player, event.blockMetadata)) {
            // Stance confirmation can acknowledge lost charge, but cannot repair a failed registry.
            EditStatus status = NetworkSavedData.editStatus(event.world, player.getUniqueID());
            if (status == EditStatus.READY) {
                if (host != null) protectContents(event, player, host, previous);
                return;
            }
            hint = removalWarning(status);
        }
        event.setCanceled(true);
        player.addChatComponentMessage(new ChatComponentTranslation(hint));
    }

    @Mod.EventHandler
    public void stopped(FMLServerStoppedEvent event) {
        harvestWarnings.clear();
        TELEMETRY.clear();
        StockUI.INSTANCE.clear();
        SurveyUI.INSTANCE.clear();
        PatternUI.INSTANCE.clear();
        BathUI.INSTANCE.clear();
        FabricationUI.INSTANCE.clear();
        BufferRouteUI.INSTANCE.clear();
        MvLineMeter.clear();
    }

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        dataTransceiver = registerItem("data_transceiver", new Item());
        controlProcessor = registerItem("control_processor", new Item());
        configurationTool = registerItem("configuration_tool", new ConfigurationTool().setMaxStackSize(1));
        monitoringCover = registerItem("monitoring_cover", new MonitoringCoverItem());
        apiaryService = registerItem("apiary_service", new ApiaryServiceCover.Plate());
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
        NetworkSavedData.Saver saver = new NetworkSavedData.Saver(owners -> {
            ((ConfigurationTool) configurationTool).cancelEdits(owners);
            harvestWarnings.keySet()
                .removeIf(player -> owners.contains(player.getUniqueID()));
        });
        MinecraftForge.EVENT_BUS.register(saver);
        FMLCommonHandler.instance()
            .bus()
            .register(saver);
        MinecraftForge.EVENT_BUS.register(this);
        FMLCommonHandler.instance()
            .bus()
            .register(this);
        GuiManager.registerFactory(TerminalUI.INSTANCE);
        GuiManager.registerFactory(StockUI.INSTANCE);
        GuiManager.registerFactory(SurveyUI.INSTANCE);
        GuiManager.registerFactory(PatternUI.INSTANCE);
        GuiManager.registerFactory(BathUI.INSTANCE);
        GuiManager.registerFactory(FabricationUI.INSTANCE);
        GuiManager.registerFactory(BufferRouteUI.INSTANCE);
        MinecraftForge.EVENT_BUS.register(SurveyUI.INSTANCE);
        if (event.getSide()
            .isClient()) ArchitectOverlay.register();
        MonitoringCover.register(new ItemStack(monitoringCover));
        ApiaryServiceCover.register(new ItemStack(apiaryService));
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
