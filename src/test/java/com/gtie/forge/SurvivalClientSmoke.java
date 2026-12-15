package com.gtie.forge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.TerminalProtocol;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Only the integrated server supplies the site and items. The client aims and presses ordinary keys. */
@SideOnly(Side.CLIENT)
public final class SurvivalClientSmoke {

    private static final String WORLD = "gtie-survival";
    private static final int Y = 128, MK = 5, CABLE = 6, TERMINAL = 7, TOOL = 8;

    private enum Action {

        PLACE_MK(-1, MK, Y - 1),
        PLACE_CABLE(0, CABLE, Y - 1),
        PLACE_TERMINAL(1, TERMINAL, Y - 1),
        SELECT(-1, TOOL, Y),
        BIND_CABLE(0, TOOL, Y),
        BIND_TERMINAL(1, TOOL, Y),
        OPEN(1, MK, Y);

        final int offset, slot, y;

        Action(int offset, int slot, int y) {
            this.offset = offset;
            this.slot = slot;
            this.y = y;
        }
    }

    private static final Action[] ACTIONS = Action.values();

    // The server publishes coordinates and identity once, then acknowledges each interaction after it settles.
    private volatile int confirmed = -1;
    private int x, z;
    private UUID owner;
    private int serverTicks, clicks, settle;
    private int menuTicks, clientTicks, sent, visible;
    private boolean started, done;

    static void register() {
        SurvivalClientSmoke test = new SurvivalClientSmoke();
        FMLCommonHandler.instance()
            .bus()
            .register(test);
        MinecraftForge.EVENT_BUS.register(test);
    }

    @SubscribeEvent
    public void interact(PlayerInteractEvent event) {
        if (event.world == null || event.world.isRemote || event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK)
            return;
        check(confirmed >= 0 && clicks == confirmed && clicks < ACTIONS.length, "unexpected server click");
        Action target = ACTIONS[clicks];
        check(
            owner.equals(event.entityPlayer.getUniqueID()) && event.entityPlayer.inventory.currentItem == target.slot
                && event.x == x + target.offset
                && event.y == target.y
                && event.z == z,
            "server target " + target);
        clicks++;
    }

    @SubscribeEvent
    public void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.getConfigurationManager().playerEntityList.isEmpty()) return;
        check(
            server.isSinglePlayer() && WORLD.equals(server.getFolderName())
                && server.getConfigurationManager().playerEntityList.size() == 1,
            "isolated server");
        EntityPlayerMP player = server.getConfigurationManager().playerEntityList.get(0);
        World world = player.worldObj;
        check(
            player.theItemInWorldManager.getGameType() == WorldSettings.GameType.SURVIVAL
                && world.provider.dimensionId == 0,
            "Survival overworld");
        if (++serverTicks == 30) {
            owner = player.getUniqueID();
            x = (int) Math.floor(player.posX);
            z = (int) Math.floor(player.posZ) + 2;
            for (int a = x - 2; a <= x + 2; a++) {
                for (int b = z - 3; b <= z + 1; b++) {
                    check(
                        world.blockExists(a, Y - 1, b) && world.isAirBlock(a, Y - 1, b)
                            && world.isAirBlock(a, Y, b)
                            && world.isAirBlock(a, Y + 1, b)
                            && world.setBlock(a, Y - 1, b, Blocks.stone),
                        "empty test site");
                }
            }
        }
        if (serverTicks == 50) {
            player.playerNetServerHandler.setPlayerLocation(x + 0.5, Y, z - 1.5, 0, 0);
            for (int slot = MK; slot <= TOOL; slot++)
                check(player.inventory.getStackInSlot(slot) == null, "empty supply slot");
            player.inventory.setInventorySlotContents(MK, controller());
            player.inventory.setInventorySlotContents(CABLE, new ItemStack(GtieMod.dataCable, 8));
            player.inventory.setInventorySlotContents(TERMINAL, new ItemStack(GtieMod.terminal));
            player.inventory.setInventorySlotContents(TOOL, new ItemStack(GtieMod.configurationTool));
            player.inventoryContainer.detectAndSendChanges();
            confirmed = 0;
            System.out.println("GTIE Survival: supplied four stacks to integrated owner");
        }
        if (confirmed < 0 || clicks == confirmed || ++settle < 6) return;
        settle = 0;
        check(stacks(player, clicks), "server counts after " + ACTIONS[confirmed]);
        BaseMetaTileEntity base = (BaseMetaTileEntity) world.getTileEntity(x - 1, Y, z);
        check(
            base != null && base.getMetaTileEntity() instanceof MTEIndustrialController
                && owner.equals(base.getOwnerUuid()),
            "MK I owner");
        DataCableTile cable = DataCableTile.loadedAt(world, x, Y, z);
        TerminalTile terminal = (TerminalTile) NetworkTile.loadedAt(world, x + 1, Y, z, Kind.TERMINAL);
        if (clicks > Action.PLACE_CABLE.ordinal()) check(cable != null && cable.ownedBy(owner), "cable owner");
        if (clicks > Action.PLACE_TERMINAL.ordinal())
            check(terminal != null && terminal.ownedBy(owner), "terminal owner");
        if (clicks > Action.BIND_CABLE.ordinal()) check(cable.connected(), "tool cable binding");
        if (clicks > Action.BIND_TERMINAL.ordinal()) {
            IndustrialNetwork network = terminal.network();
            check(
                terminal.connected() && network == cable.network()
                    && network.canEdit(owner)
                    && network.boundNodes()
                        .size() == 3
                    && ((MTEIndustrialController) base.getMetaTileEntity()).serves(network),
                "one connected network");
        }
        if (clicks == ACTIONS.length) {
            check(
                player.getHeldItem() == null && player.openContainer instanceof ModularContainer
                    && ((ModularContainer) player.openContainer).getGuiData() instanceof TerminalUI.Opening
                    && player.openContainer.canInteractWith(player)
                    && player.openContainer.inventorySlots.isEmpty(),
                "authorized server terminal");
        }
        System.out.println("GTIE Survival: server confirmed " + ACTIONS[confirmed]);
        confirmed = clicks;
    }

    private static ItemStack controller() {
        return GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1);
    }

    private static boolean stacks(EntityPlayer player, int count) {
        return ItemStack.areItemStacksEqual(count == 0 ? controller() : null, player.inventory.getStackInSlot(MK))
            && ItemStack.areItemStacksEqual(
                new ItemStack(GtieMod.dataCable, count < 2 ? 8 : 7),
                player.inventory.getStackInSlot(CABLE))
            && ItemStack.areItemStacksEqual(
                count < 3 ? new ItemStack(GtieMod.terminal) : null,
                player.inventory.getStackInSlot(TERMINAL))
            && ItemStack
                .areItemStacksEqual(new ItemStack(GtieMod.configurationTool), player.inventory.getStackInSlot(TOOL));
    }

    @SubscribeEvent
    public void client(TickEvent.ClientTickEvent event) throws IOException {
        if (event.phase != TickEvent.Phase.END || done) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!started) {
            if (!(mc.currentScreen instanceof GuiMainMenu) || mc.theWorld != null || ++menuTicks < 60) return;
            check(Files.notExists(Paths.get("saves", WORLD)), "fresh world");
            started = true;
            mc.gameSettings.pauseOnLostFocus = false;
            mc.gameSettings.showInventoryAchievementHint = false;
            mc.launchIntegratedServer(
                WORLD,
                WORLD,
                new WorldSettings(42L, WorldSettings.GameType.SURVIVAL, false, false, WorldType.FLAT));
            return;
        }
        check(++clientTicks < 1200, "timeout sent=" + sent + " confirmed=" + confirmed);
        if (sent != confirmed || mc.thePlayer == null || mc.theWorld == null || mc.thePlayer.posY < Y) return;
        check(
            mc.thePlayer.getUniqueID()
                .equals(owner) && !mc.playerController.isInCreativeMode(),
            "local Survival owner");
        if (!stacks(mc.thePlayer, sent)) return;
        if (sent == ACTIONS.length) {
            if (!(mc.thePlayer.openContainer instanceof ModularContainer)
                || !(mc.currentScreen instanceof GuiContainerWrapper)) return;
            ModularContainer container = (ModularContainer) mc.thePlayer.openContainer;
            TerminalUI.PageSync sync = (TerminalUI.PageSync) container.getSyncManager()
                .findSyncHandlerNullable("telemetry", 0);
            TerminalProtocol page = sync == null ? null : sync.display();
            if (page == null) return;
            check(
                ((GuiContainerWrapper) mc.currentScreen).inventorySlots == container
                    && container.inventorySlots.isEmpty()
                    && page.page.total == 0
                    && page.page.rows.isEmpty()
                    && mc.thePlayer.getHeldItem() == null,
                "read-only empty client page");
            if (++visible < 20) return;
            check(
                mc.theWorld.getTileEntity(x - 1, Y, z) instanceof BaseMetaTileEntity
                    && ((BaseMetaTileEntity) mc.theWorld.getTileEntity(x - 1, Y, z)).getMetaTileID()
                        == MTEIndustrialController.ID
                    && mc.theWorld.getBlock(x, Y, z) == GtieMod.dataCable
                    && mc.theWorld.getBlock(x + 1, Y, z) == GtieMod.terminal,
                "client blocks after server confirmation");
            done = true;
            // Follow GuiIngameMenu's Save and Quit path. loadWorld(null) waits for the server to stop.
            MinecraftServer integrated = mc.getIntegratedServer();
            mc.thePlayer.closeScreen();
            mc.theWorld.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
            mc.displayGuiScreen(new GuiMainMenu());
            check(
                integrated.isServerStopped() && mc.theWorld == null && mc.currentScreen instanceof GuiMainMenu,
                "return to main menu after shutdown");
            Files.createFile(Paths.get("survival-client.passed"));
            System.out.println(
                "GTIE PASS: Survival client, seven interactions, owner, seven cables and tool, read-only terminal");
            mc.shutdown();
            return;
        }
        if (mc.currentScreen != null || !mc.thePlayer.onGround) return;
        Action action = ACTIONS[sent];
        if (mc.thePlayer.inventory.currentItem != action.slot) {
            KeyBinding.onTick(mc.gameSettings.keyBindsHotbar[action.slot].getKeyCode());
            return;
        }
        int tx = x + action.offset;
        double dx = tx + 0.5 - mc.thePlayer.posX, dz = z + 0.5 - mc.thePlayer.posZ;
        double dy = action.y + (action.y == Y ? 0.5 : 1) - mc.thePlayer.posY;
        mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        mc.thePlayer.rotationPitch = (float) Math.toDegrees(Math.atan2(-dy, Math.hypot(dx, dz)));
        mc.entityRenderer.getMouseOver(1F);
        MovingObjectPosition hit = mc.objectMouseOver;
        check(
            hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                && hit.blockX == tx
                && hit.blockY == action.y
                && hit.blockZ == z
                && (action.y == Y || hit.sideHit == 1),
            "client aim " + action);
        KeyBinding.onTick(mc.gameSettings.keyBindUseItem.getKeyCode());
        sent++;
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError("GTIE Survival: " + message);
    }
}
