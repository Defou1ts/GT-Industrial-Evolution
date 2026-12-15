package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.check;
import static com.gtie.forge.SurvivalQuestSmoke.EXPECTED;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.common.MinecraftForge;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.NetworkRegistry;

import betterquesting.api.api.QuestingAPI;
import betterquesting.api.properties.NativeProps;
import betterquesting.questing.QuestDatabase;
import betterquesting.storage.QuestSettings;
import bq_standard.handlers.EventHandler;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Cold client on Gradle's private copy. Never install a chapter, give items or set progress. */
@SideOnly(Side.CLIENT)
public final class QuestRestartSmoke {

    private static final String WORLD = "gtie-survival";
    private static final Path SAVE = Paths.get("saves", WORLD);
    private final SurvivalQuestSmoke book = new SurvivalQuestSmoke();
    private UUID owner;
    private NBTTagList inventory;
    private byte[] assemblyRecord;
    private List<Node> expectedNodes;
    private Map<UUID, Long> timestamps;
    private int menuTicks, clientTicks, serverTicks;
    private boolean started, done;
    private volatile boolean verified;

    static void register() {
        QuestRestartSmoke test = new QuestRestartSmoke();
        FMLCommonHandler.instance()
            .bus()
            .register(test);
        MinecraftForge.EVENT_BUS.register(test.book);
    }

    @SubscribeEvent
    public void client(TickEvent.ClientTickEvent event) throws IOException {
        if (event.phase != TickEvent.Phase.END || done) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!started) {
            if (!(mc.currentScreen instanceof GuiMainMenu) || mc.theWorld != null || ++menuTicks < 60) return;
            check(QuestDatabase.INSTANCE.isEmpty(), "empty BQ before cold start");
            checkSave(mc.gameSettings.language);
            if (SurvivalClientSmoke.KIT) assemblyRecord = Files.readAllBytes(Paths.get("assembly.eu"));
            started = true;
            mc.gameSettings.pauseOnLostFocus = false;
            mc.gameSettings.showInventoryAchievementHint = false;
            mc.launchIntegratedServer(WORLD, WORLD, null);
            return;
        }
        check(++clientTicks < 900, "quest restart timeout");
        if (!verified || mc.thePlayer == null || mc.theWorld == null) return;
        check(
            owner.equals(mc.thePlayer.getUniqueID()) && !mc.playerController.isInCreativeMode(),
            "local Survival owner");
        if (!book.reopen(mc, owner)) return;
        check(inventory.equals(mc.thePlayer.inventory.writeToNBT(new NBTTagList())), "client inventory changed");
        done = true;
        MinecraftServer integrated = mc.getIntegratedServer();
        mc.theWorld.sendQuittingDisconnectingPacket();
        mc.loadWorld(null);
        mc.displayGuiScreen(new GuiMainMenu());
        check(integrated.isServerStopped() && mc.theWorld == null, "quest restart shutdown");
        checkSave(mc.gameSettings.language);
        Files.createFile(Paths.get("quest-restart.passed"));
        System.out.println(
            "GTIE PASS: BQ cold restart, " + EXPECTED + " original timestamps, same owner, inventory and network");
        mc.shutdown();
    }

    @SubscribeEvent
    public void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || verified) return;
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.getConfigurationManager().playerEntityList.isEmpty()) return;
        check(
            server.isSinglePlayer() && WORLD.equals(server.getFolderName())
                && server.getConfigurationManager().playerEntityList.size() == 1,
            "isolated quest restart");
        EntityPlayerMP player = server.getConfigurationManager().playerEntityList.get(0);
        check(
            owner.equals(player.getUniqueID()) && owner.equals(QuestingAPI.getQuestingUUID(player))
                && player.theItemInWorldManager.getGameType() == WorldSettings.GameType.SURVIVAL
                && player.dimension == 0
                && !QuestSettings.INSTANCE.getProperty(NativeProps.EDIT_MODE),
            "restored owner");
        // Cover the 200-tick cache refresh and the next 60-tick passive completion pass.
        serverTicks++;
        if (serverTicks == 1 || serverTicks == 205) EventHandler.schedulePlayerInventoryCheck(player);
        if (serverTicks == 1 || serverTicks % 60 == 0 || serverTicks == 270) {
            check(inventory.equals(player.inventory.writeToNBT(new NBTTagList())), "server inventory changed");
            QuestClientSmoke.verifyProgress(QuestDatabase.INSTANCE, owner, EXPECTED, "live restart");
            check(
                timestamps.equals(QuestClientSmoke.credits(QuestDatabase.INSTANCE, owner, EXPECTED)),
                "changed live credit");
        }
        if (serverTicks != 270) return;
        IndustrialNetwork live = checkNetwork(NetworkSavedData.get(player.worldObj), owner, expectedNodes);
        UUID firstCable = checkCables((WorldServer) player.worldObj, live);
        if (SurvivalClientSmoke.KIT) {
            check(SurvivalClientSmoke.deployedStacks(player), "restored crafted inventory");
            RecipeSmoke kit = new RecipeSmoke(player, RecipeSmoke.Mode.DEPLOYED);
            kit.verifyCollected();
            UUID replacement = SurvivalClientSmoke.REPAIR ? firstCable : null;
            check(
                Arrays.equals(assemblyRecord, SurvivalKitSmoke.record(kit.balances(), replacement)),
                "changed Assembler balances or replacement UUID");
            if (replacement != null)
                System.out.println("GTIE BQ restart: same replacement cable, six spare cables and one tool");
            System.out
                .println("GTIE BQ restart: seven owned Assemblers, unchanged EU, selectors and one spare transceiver");
        }
        IGregTechTileEntity tile = GtTelemetryAdapter.ownedMachine(player.worldObj, live.controllerPosition(), owner);
        check(
            tile != null && tile.getMetaTileEntity() instanceof MTEIndustrialController
                && ((MTEIndustrialController) tile.getMetaTileEntity()).serves(live)
                && !tile.isActive()
                && tile.getStoredEU() == 0,
            "restored MK I owner and safe stop");
        Pos controller = live.controllerPosition();
        Pos supply = new Pos(controller.dimension, controller.x - 1, controller.y, controller.z);
        IGregTechTileEntity buffer = GtTelemetryAdapter.ownedMachine(player.worldObj, supply, owner);
        check(buffer != null && buffer.getStoredEU() == SurvivalPowerSmoke.RECIPE_REMAINING, "restored buffer balance");
        GtTelemetryAdapter telemetry = new GtTelemetryAdapter(player.worldObj, owner);
        Set<Pos> hosts = new HashSet<>();
        for (Node node : live.boundNodes()) {
            check(live.isLoaded(node.id) && live.connected(node.id), "automatic rejoin " + node.kind);
            if (node.kind == IndustrialNetwork.Kind.SENSOR) {
                IGregTechTileEntity host = telemetry.verified(live, node);
                int energy = node.pos.y == controller.y ? SurvivalRecipeSmoke.FINAL : 128;
                check(host != null && !host.isActive() && host.getStoredEU() == energy, "restored cover and host EU");
                hosts.add(node.pos);
                IndustrialNetwork.Snapshot sample = live.snapshot(node.id, GtieMod.TELEMETRY.tick());
                check(sample.state == IndustrialNetwork.State.NO_POWER && sample.reading == null, "cold sensor");
            }
        }
        check(hosts.size() == (SurvivalClientSmoke.EXPAND ? 8 : 1), "restored machine count");
        check(
            QuestDatabase.INSTANCE.get(NetworkMilestone.DIAGNOSE.quest)
                .isUnlocked(owner)
                && QuestDatabase.INSTANCE.get(NetworkMilestone.EXPAND.quest)
                    .isUnlocked(owner) == (EXPECTED >= 11),
            "restored unlocks");
        System.out.println(
            "GTIE BQ restart: " + expectedNodes.size()
                + " nodes rejoined, NO_POWER, unchanged credits after 270 ticks");
        verified = true;
    }

    private UUID checkCables(WorldServer world, IndustrialNetwork live) {
        Pos root = live.controllerPosition();
        Pos first = new Pos(root.dimension, root.x + 1, root.y, root.z);
        UUID firstCable = null;
        int count = 0;
        for (Node node : live.boundNodes()) {
            if (node.kind != IndustrialNetwork.Kind.CABLE) continue;
            DataCableTile cable = CableSmoke.cable(world, node.pos);
            check(
                node.id.equals(cable.nodeId()) && cable.ownedBy(owner) && cable.connected() && cable.network() == live,
                "restored cable identity, owner and connection");
            if (first.equals(node.pos)) firstCable = cable.nodeId();
            count++;
        }
        check(firstCable != null && count == (SurvivalClientSmoke.EXPAND ? 10 : 1), "restored cable layout");
        System.out.println("GTIE BQ restart: owned cable tiles matching the registry = " + count);
        return firstCable;
    }

    private void checkSave(String locale) throws IOException {
        NBTTagCompound player = read("level.dat").getCompoundTag("Data")
            .getCompoundTag("Player");
        UUID id = new UUID(player.getLong("UUIDMost"), player.getLong("UUIDLeast"));
        NBTTagList items = player.getTagList("Inventory", 10);
        check(
            items.tagCount() > 0 && items.equals(read("playerdata/" + id + ".dat").getTagList("Inventory", 10)),
            "matching saved inventories");
        if (!started) {
            owner = id;
            inventory = items;
        }
        check(owner.equals(id) && inventory.equals(items), "saved owner or inventory changed");
        IndustrialNetwork saved = savedNetwork(owner, expectedNodes);
        if (!started) expectedNodes = saved.boundNodes();
        Path directory = SAVE.resolve("betterquesting");
        QuestDatabase db = QuestClientSmoke.readChapter(directory, locale);
        QuestClientSmoke.readProgress(db, directory, owner, EXPECTED);
        Map<UUID, Long> current = QuestClientSmoke.credits(db, owner, EXPECTED);
        if (!started) timestamps = current;
        check(timestamps.equals(current), "changed saved credit");
    }

    static IndustrialNetwork savedNetwork(UUID owner, List<Node> expected) throws IOException {
        NetworkSavedData data = new NetworkSavedData(NetworkSavedData.KEY);
        data.readFromNBT(read("data/gtie_networks.dat").getCompoundTag("data"));
        return checkNetwork(data.registry(), owner, expected);
    }

    private static IndustrialNetwork checkNetwork(NetworkRegistry registry, UUID owner, List<Node> expected) {
        check(
            registry != null && registry.networks()
                .size() == 1,
            "one saved network");
        IndustrialNetwork current = registry.networks()
            .iterator()
            .next();
        int members = SurvivalClientSmoke.EXPAND ? 21 : 4;
        check(
            owner.equals(current.owner()) && current.boundNodes()
                .size() == members && current.sensorCount() == (SurvivalClientSmoke.EXPAND ? 9 : 1),
            "saved network owner and membership");
        if (expected != null) {
            check(expected.size() == members, "expected members");
            for (Node original : expected)
                check(original.matches(current.node(original.id)), "changed saved node " + original.kind);
        }
        return current;
    }

    private static NBTTagCompound read(String name) throws IOException {
        try (InputStream input = Files.newInputStream(SAVE.resolve(name))) {
            return CompressedStreamTools.readCompressed(input);
        }
    }
}
