package com.gtie.forge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.UUID;

import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.NetworkRegistry;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartedEvent;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Test-only mod loaded by runServer -PgtieSmoke. Runs on real GT server ticks. */
@Mod(modid = "gtiesmoke", name = "GTIE controller smoke test", version = "1", dependencies = "required-after:gtie")
public final class ControllerSmoke {

    private final String mode = System.getProperty("gtie.smoke", "");
    private final boolean migrate = "migrate".equals(mode);
    private final boolean restore = migrate || "restore".equals(mode);
    private BaseMetaTileEntity tile;
    private ToolSmoke tool;
    private RecipeSmoke recipes;
    private KitDeploymentSmoke deployment;
    private KitRestartSmoke restart;
    private StaleLinkSmoke recovery;
    private LineMeterSmoke meter, twoCables;
    private ControllerLineSmoke mixedLine, splitLine;
    private PatternSmoke patterns, pairedPatterns, wirePatterns;
    private BathSmoke bath, primedBath;
    private FabricationSmoke pair;
    private SectionSmoke section;
    private Runnable checkDrive, checkWater, checkItems;
    private java.util.function.BooleanSupplier orders, apiary;
    private CoverSmoke cover;
    private PowerSmoke power;
    private QuestSmoke quests;
    private QuestWorldSmoke questWorld;
    private UUID owner;
    private int ticks;

    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        if (Boolean.getBoolean("gtie.questReceipt")) QuestReceiptSmoke.register();
        if (event.getSide()
            .isClient() && Boolean.getBoolean("gtie.survivalClient")) SurvivalClientSmoke.register();
        if (event.getSide()
            .isClient() && Boolean.getBoolean("gtie.questRestart")) QuestRestartSmoke.register();
        String snapshots = System.getProperty("gtie.questSnapshots");
        if (event.getSide()
            .isClient() && snapshots != null) {
            FMLCommonHandler.instance()
                .bus()
                .register(new QuestClientSmoke(Paths.get(snapshots)));
        }
    }

    @Mod.EventHandler
    public void place(FMLServerStartedEvent event) throws IOException {
        MinecraftServer server = MinecraftServer.getServer();
        if (server.isSinglePlayer()) return;
        require("127.0.0.1".equals(server.getHostname()) && "gtie-smoke".equals(server.getFolderName()), "test world");
        WorldServer world = server.worldServerForDimension(0);
        ChunkCoordinates spawn = world.getSpawnPoint();
        int x = spawn.posX, y = 128, z = spawn.posZ;
        require(world.blockExists(x, y, z), "loaded test position");
        IMetaTileEntity prototype = GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID];
        require(prototype instanceof MTEIndustrialController, "registered controller");
        FakePlayer player = FakePlayerFactory.getMinecraft(world);
        if ("kit".equals(mode)) recipes = new RecipeSmoke(world, RecipeSmoke.Mode.KIT);
        if ("kit-verify".equals(mode) || "kit-deploy".equals(mode))
            recipes = new RecipeSmoke(world, RecipeSmoke.Mode.VERIFY);
        if ("kit-restart".equals(mode)) restart = new KitRestartSmoke(world);
        if (recipes != null || restart != null || "quest-seed".equals(mode)) {
            if ("quest-seed".equals(mode)) PopulatedQuestSmoke.seed(player);
            FMLCommonHandler.instance()
                .bus()
                .register(this);
            return;
        }
        String staging = System.getProperty("gtie.questStaging");
        if (Boolean.getBoolean("gtie.questWorld")) {
            questWorld = new QuestWorldSmoke(player, mode, staging);
            if ("quest-verify".equals(mode)) {
                pass();
                return;
            }
        } else if (staging != null) {
            quests = QuestSmoke.verify(
                player,
                Paths.get(staging)
                    .toFile());
        }
        owner = player.getUniqueID();
        if ("save".equals(mode) && questWorld == null
            && cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2")) {
            MeStockSmoke.place(world, x, y + 38, z);
            MeStockSmoke.placeGlass(world, x, y + 39, z, player);
            orders = new MeOrderSmoke(world, x, y + 44, z);
            patterns = new PatternSmoke(world, x, y + 66, z, false);
            pairedPatterns = new PatternSmoke(world, x, y + 69, z, true);
            wirePatterns = new PatternSmoke(world, x, y + 76, z, true, true);
        }
        if ("save".equals(mode) && questWorld == null && cpw.mods.fml.common.Loader.isModLoaded("Forestry"))
            // Keep sky access clear of the GT and ME fixtures even when spawn is at the chunk center.
            apiary = new ApiarySmoke(world, x, y + 50, (z & ~15) + 3);
        if ("save".equals(mode) && questWorld == null) {
            meter = new LineMeterSmoke(world, x, y + 58, z, false);
            twoCables = new LineMeterSmoke(world, x, y + 61, z, true);
            mixedLine = new ControllerLineSmoke(world, x, y + 64, z, prototype.getStackForm(1), false);
            splitLine = new ControllerLineSmoke(world, x, y + 64, z, prototype.getStackForm(1), true);
        }
        if ("save".equals(mode) && questWorld == null) {
            checkWater = GalleryWaterSmoke.prepare(world, x, z);
            checkItems = GalleryItemsSmoke.prepare(world, x, z);
            bath = new BathSmoke(world, x, y + 72, z, false);
            primedBath = new BathSmoke(world, x, y + 72, z, true);
        }
        if ("save".equals(mode) && questWorld == null) pair = new FabricationSmoke(world, x, y + 78, z);
        if ("save".equals(mode) && questWorld == null) section = new SectionSmoke(world, x, y + 84, z);
        if (!restore) {
            ItemStack stack = prototype.getStackForm(1);
            require(world.isAirBlock(x, y, z), "empty test position");
            require(
                ((ItemBlock) stack.getItem()).placeBlockAt(stack, player, world, x, y, z, 1, 0.5F, 0.5F, 0.5F, 0),
                "placement");
        }
        tile = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        require(
            tile.getMetaTileEntity() instanceof MTEIndustrialController && tile.getMetaTileEntity() != prototype,
            "per-placement MTE");
        require(tile.getInputVoltage() == 128 && tile.getEUCapacity() == 8192 && !tile.isEnetOutput(), "MV input");
        if (restore) {
            IndustrialNetwork network = NetworkSavedData.get(world)
                .find(owner, rootNode());
            if (migrate) {
                require(network == null, "expected pre-registry identities only");
            } else {
                require(
                    network != null && network.boundNodes()
                        .size() == 5,
                    "missing declared network");
                for (Node member : network.boundNodes())
                    require(!network.isLoaded(member.id), "member revived on restart");
                System.out.println(
                    "GTIE PASS: offline controller, terminal, two cables and macerator sensor before first tick");
            }
            expect(false, 8176);
            require(!tile.isAllowedToWork(), "restart must preserve disabled state");
            require(tile.getInputAmperage() == 0, "unverified identity accepting EU");
            require(
                identity(tile).toString()
                    .equals(new String(Files.readAllBytes(Paths.get("controller.uuid")), StandardCharsets.UTF_8)),
                "UUID changed across restart");
        } else {
            require(tile.getInputAmperage() == 1, "MV amperage");
        }
        require(
            owner.equals(tile.getOwnerUuid()) && tile.getMetaTileEntity()
                .isAccessAllowed(player),
            "owner");
        if ("power".equals(mode)) power = new PowerSmoke(world, tile, player);
        else cover = new CoverSmoke(world, tile, player, mode);
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public void beforePolling(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && tool != null) tool.beforePolling();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void meterTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && meter != null && meter.tick()) meter = null;
        if (event.phase == TickEvent.Phase.END && twoCables != null && twoCables.tick()) twoCables = null;
        if (event.phase == TickEvent.Phase.END && mixedLine != null && mixedLine.tick()) mixedLine = null;
        if (event.phase == TickEvent.Phase.END && splitLine != null && splitLine.tick()) splitLine = null;
        if (event.phase == TickEvent.Phase.END && patterns != null && patterns.tick()) patterns = null;
        if (event.phase == TickEvent.Phase.END && pairedPatterns != null && pairedPatterns.tick())
            pairedPatterns = null;
        if (event.phase == TickEvent.Phase.END && wirePatterns != null && wirePatterns.tick()) wirePatterns = null;
        if (event.phase == TickEvent.Phase.END && bath != null && bath.tick()) bath = null;
        if (event.phase == TickEvent.Phase.END && primedBath != null && primedBath.tick()) primedBath = null;
        if (event.phase == TickEvent.Phase.END && pair != null && pair.tick()) pair = null;
        if (event.phase == TickEvent.Phase.END && section != null && section.tick()) section = null;
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) throws IOException {
        if (event.phase != TickEvent.Phase.END) return;
        if ("quest-seed".equals(mode)) {
            if (++ticks == 1) pass();
            return;
        }
        if (restart != null) {
            if (restart.tick()) pass();
            return;
        }
        if (recovery != null) {
            if (apiary != null && apiary.getAsBoolean()) apiary = null;
            if (orders != null && orders.getAsBoolean()) orders = null;
            if (recovery.tick()) {
                require(
                    meter == null && twoCables == null && mixedLine == null && splitLine == null,
                    "E1 meter timeout");
                require(patterns == null, "P1 timeout");
                require(pairedPatterns == null, "P1b timeout");
                require(wirePatterns == null, "P1c timeout");
                require(bath == null, "F1 timeout");
                require(primedBath == null, "F1b timeout");
                require(pair == null, "M1a timeout");
                require(section == null, "M1b timeout");
                require(orders == null, "ME order calculation timeout");
                require(apiary == null, "apiary timeout");
                if (checkDrive != null) checkDrive.run();
                if (checkWater != null) checkWater.run();
                if (checkItems != null) checkItems.run();
                pass();
            }
            return;
        }
        if ("kit-deploy".equals(mode)) {
            if (deployment == null) {
                if (recipes.tick()) deployment = recipes.deploy();
            } else if (deployment.tick()) pass();
            return;
        }
        if (recipes != null || tool != null) {
            if (recipes != null && recipes.tick()) recipes = null;
            if (tool != null && tool.tick()) tool = null;
            if (recipes == null && tool == null) pass();
            return;
        }
        if (tile == null) return;
        // GT initializes electric input faces after its first 20 ticks.
        int step = ++ticks - 25;
        if (step < 0) return;
        if (power != null) {
            if (power.tick(step)) pass();
            return;
        }
        if (quests != null) quests.powerStep.accept(step);
        if (questWorld != null) questWorld.tick(step, (MTEIndustrialController) tile.getMetaTileEntity());
        if (step == 0) cover.install();
        if (restore) {
            if (step == 0) {
                expect(false, 8176);
                if ("restore".equals(mode)) SurveySmoke.platform(tile);
                if (migrate) cover.checkDiagnostic("unavailable");
                else cover.checkDiagnostic("mk1.disabled", 8176L, 8192L, 16L);
                IndustrialNetwork saved = NetworkSavedData.get(tile.getWorld())
                    .find(owner, rootNode());
                require(
                    migrate ? saved == null : saved != null && !saved.controllerLoaded(),
                    "diagnosis activated root");
                require(tile.getInputAmperage() == 0 && !tile.isAllowedToWork(), "cold diagnostic unlocked input");
                tile.enableWorking();
            } else {
                expect(true, 8176 - 16L * step);
                if (migrate && step == 12) {
                    IndustrialNetwork network = NetworkSavedData.get(tile.getWorld())
                        .find(owner, rootNode());
                    require(
                        network.boundNodes()
                            .size() == 1,
                        "legacy tiles implicitly claimed");
                    cover.bindLegacyChain();
                }
                if (questWorld != null && !questWorld.observeTelemetry(step, tile, cover.macerator())) return;
                if (!migrate || step == 13) finish(true);
            }
        } else if (step == 0) {
            expect(false, 0);
            require(tile.injectEnergyUnits(ForgeDirection.NORTH, 128, 2) == 1, "one MV amp");
            require(tile.injectEnergyUnits(ForgeDirection.SOUTH, 128, 1) == 0, "shared input limit");
        } else if (step <= 8) {
            expect(true, 128 - 16 * step);
            if (step == 1) roundTrip();
        } else if (step == 9) {
            expect(false, 0);
            inject(15);
        } else if (step == 10) {
            expect(false, 15);
            cover.checkDiagnostic("mk1.low_power", 15L, 8192L, 16L);
            inject(1);
            cover.checkDiagnostic("mk1.ready", 16L, 8192L, 16L);
        } else if (step == 11) {
            expect(true, 0);
            cover.checkDiagnostic("mk1.running", 0L, 8192L, 16L);
            tile.disableWorking();
            inject(128);
        } else if (step == 12) {
            expect(false, 128);
            cover.checkDiagnostic("mk1.disabled", 128L, 8192L, 16L);
            tile.enableWorking();
            tile.setOwnerUuid(UUID.randomUUID());
        } else if (step == 13) {
            expect(false, 128);
            cover.checkDiagnostic("denied");
            tile.setOwnerUuid(owner);
        } else if (step <= 85) {
            // Net 112 EU per tick. The last full packet must take the store from 8064 to 8192.
            expect(true, (step - 13) * 112);
            if (step == 14) cover.checkDiagnostic("mk1.running", 112L, 8192L, 16L);
            if (step == 85) cover.checkDiagnostic("mk1.running", 8064L, 8192L, 16L);
            inject(128);
            if (step == 85) cover.checkDiagnostic("mk1.running", 8192L, 8192L, 16L);
        } else {
            expect(true, 8192 - 16);
            require(tile.injectEnergyUnits(ForgeDirection.NORTH, 128, 1) == 0, "no partial packet overflow");
            boolean save = "save".equals(mode);
            if (save) {
                tile.disableWorking();
                Files.write(
                    Paths.get("controller.uuid"),
                    identity(tile).toString()
                        .getBytes(StandardCharsets.UTF_8));
            }
            finish(!save);
        }
    }

    static UUID identity(BaseMetaTileEntity tile) {
        NBTTagCompound tag = new NBTTagCompound();
        tile.writeToNBT(tag);
        NBTTagCompound id = tag.getCompoundTag("gtieController");
        require(id.getInteger("version") == 1, "controller schema");
        return new UUID(id.getLong("most"), id.getLong("least"));
    }

    private Node rootNode() {
        Pos pos = new Pos(tile.getWorld().provider.dimensionId, tile.xCoord, tile.yCoord, tile.zCoord);
        return new Node(identity(tile), Kind.CONTROLLER, pos, 63);
    }

    private void finish(boolean remove) throws IOException {
        if (restore) cover.checkRecoveredSensor();
        if (!mode.isEmpty()) TerminalSmoke.restart(tile, mode);
        CableSmoke.exercise(tile, owner, mode, questWorld == null ? null : questWorld.repair);
        cover.finish();
        WorldServer world = (WorldServer) tile.getWorld();
        NetworkRegistry registry = NetworkSavedData.get(world);
        Node root = rootNode();
        require(
            registry.find(owner, root)
                .boundNodes()
                .size() == (remove ? 1 : 5),
            "declared membership count");
        require(registry.find(UUID.randomUUID(), root) == null, "foreign network");
        if (remove) {
            tile.getWorld()
                .setBlockToAir(tile.getXCoord(), tile.getYCoord(), tile.getZCoord());
            require(tile.isDead(), "removal");
            require(registry.find(owner, root) == null, "controller reservation leaked");
        }
        if ("save".equals(mode) && questWorld == null) {
            StockSmoke.exercise(world, root.pos);
            if (cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2"))
                checkDrive = MeStockSmoke.exercise(world, root.pos);
            recovery = new StaleLinkSmoke(world, tile, registry.find(owner, root), cover);
            return;
        }
        tile = null;
        if (mode.isEmpty()) {
            // An empty WorldServer stops ticking machines after 1200 ticks. Overlap the chunk unload wait.
            recipes = new RecipeSmoke(world, RecipeSmoke.Mode.SINGLE);
            tool = new ToolSmoke(world, quests);
            return;
        }
        pass();
    }

    private void pass() throws IOException {
        Files.createFile(Paths.get("controller.passed"));
        System.out.println("GTIE PASS: controller smoke " + (mode.isEmpty() ? "single run" : mode));
        MinecraftServer.getServer()
            .initiateShutdown();
    }

    private void roundTrip() {
        NBTTagCompound tag = new NBTTagCompound();
        tile.writeToNBT(tag);
        require(tag.hasKey("gtieController", 10) && tag.getLong("mStoredEnergy") == 112, "serialized GT buffer");
        BaseMetaTileEntity copy = new BaseMetaTileEntity();
        copy.readFromNBT(tag);
        require(copy.getStoredEU() == 112 && !copy.isActive() && owner.equals(copy.getOwnerUuid()), "cold reload");
        NBTTagCompound saved = new NBTTagCompound();
        copy.writeToNBT(saved);
        require(
            tag.getTag("gtieController")
                .equals(saved.getTag("gtieController")),
            "stable identity");
        tag.getCompoundTag("gtieController")
            .setInteger("version", 999);
        copy.readFromNBT(tag);
        require(copy.getInputAmperage() == 0, "future schema stopped");
        copy.writeToNBT(saved);
        require(
            saved.getCompoundTag("gtieController")
                .getInteger("version") == 999,
            "future data preserved");
    }

    private void inject(long voltage) {
        require(tile.injectEnergyUnits(ForgeDirection.NORTH, voltage, 1) == 1, "packet " + voltage);
    }

    private void expect(boolean active, long energy) {
        if (cover != null) cover.expect(active, energy);
        require(
            tile.isActive() == active && tile.getStoredEU() == energy,
            "tick " + ticks
                + " expected "
                + active
                + "/"
                + energy
                + " got "
                + tile.isActive()
                + "/"
                + tile.getStoredEU());
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError("GTIE smoke: " + message);
    }
}
