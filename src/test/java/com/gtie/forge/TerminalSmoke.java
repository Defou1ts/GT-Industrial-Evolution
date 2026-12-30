package com.gtie.forge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.api.RecipeViewerSettings;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.ModularSyncManager;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.WidgetTree;
import com.gtie.domain.ControllerPower;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** GuiManager skips fake players. Construct its server container without opening a network connection. */
final class TerminalSmoke {

    private final EntityPlayerMP owner;
    private final TerminalTile tile;
    private TerminalSession session;
    private final ModularContainer container;
    private byte[] filter;

    TerminalSmoke(EntityPlayerMP owner, EntityPlayerMP stranger, TerminalTile tile) {
        this.owner = owner;
        this.tile = tile;
        require(tile != null && tile.connected(), "connected terminal");
        session = TerminalSession.open(owner, tile);
        require(session != null && TerminalSession.open(stranger, tile) == null, "owner only");
        Pos location = new Pos(owner.dimension, tile.xCoord, tile.yCoord, tile.zCoord);
        require(
            Survey.inspect(owner, location) == Survey.Cell.TERMINAL
                && Survey.inspect(stranger, location) == Survey.Cell.PRIVATE,
            "Architect terminal permissions");
        TerminalUI factory = TerminalUI.INSTANCE;
        require(!factory.canInteractWith(owner, factory.readGuiData(owner, null)), "forged opening");
        TerminalUI.Opening opening = new TerminalUI.Opening(owner, session);
        UISettings settings = new UISettings(RecipeViewerSettings.DUMMY);
        settings.defaultCanInteractWith(factory, opening);
        ModularSyncManager manager = new ModularSyncManager(false);
        PanelSyncManager sync = new PanelSyncManager(manager, true);
        ModularPanel panel = factory.createPanel(opening, sync, settings);
        WidgetTree.collectSyncValues(sync, panel);
        container = factory.createContainer();
        container.construct(owner, manager, settings, panel.getName(), opening);
        require(container.canInteractWith(owner), "owner container");
        require(!container.canInteractWith(stranger), "foreign container");
        require(container.inventorySlots.isEmpty(), "read-only server container");
        require(page(owner, null) == null, "non-current container");
        owner.openContainer = container;
        require(page(stranger, null) == null, "foreign viewer");
        System.out.println("GTIE PASS: AR-17 owned MK I, private to visitor, no foreign telemetry");
    }

    boolean acceptsOwner() {
        return container.canInteractWith(owner);
    }

    TerminalProtocol page(EntityPlayerMP viewer, byte[] request) {
        byte[][] result = new byte[1][];
        int chunks = tile.getWorldObj()
            .getChunkProvider()
            .getLoadedChunkCount();
        session.send(viewer, GtieMod.TELEMETRY.tick(), request, bytes -> result[0] = bytes);
        require(
            tile.getWorldObj()
                .getChunkProvider()
                .getLoadedChunkCount() == chunks,
            "terminal loaded a chunk");
        if (result[0] == null) return null;
        TerminalProtocol data = TerminalProtocol.decode(result[0]);
        Pos root = tile.network()
            .controllerPosition();
        require(
            viewer == owner && data != null
                && data.controller != null
                && data.controller.x == root.x
                && data.controller.y == root.y
                && data.controller.z == root.z,
            "unexpected MK I address or viewer");
        return data;
    }

    ControllerPower checkPage(State state, BaseMetaTileEntity machine) {
        return checkPage(state, machine, ForgeDirection.WEST);
    }

    private Row checkReading(TerminalProtocol data, State state, BaseMetaTileEntity machine, ForgeDirection face) {
        require(data != null && data.page.total == 1 && data.page.index == 0, "first page");
        Row row = data.page.rows.get(0);
        require(
            row.state == state && row.x == machine.xCoord
                && row.y == machine.yCoord
                && row.z == machine.zCoord
                && row.face == face.ordinal(),
            "monitored machine position and state");
        require(
            state == State.IDLE ? row.stored == machine.getStoredEU() && row.capacity == machine.getEUCapacity()
                : row.stored == -1 && row.capacity == -1,
            "cached values and power loss");
        return row;
    }

    void checkUnfilteredPage(State state, BaseMetaTileEntity machine, ForgeDirection face) {
        checkReading(page(owner, null), state, machine, face);
        rejectEarlyUpdate();
    }

    ControllerPower checkPage(State state, BaseMetaTileEntity machine, ForgeDirection face) {
        TerminalProtocol data = page(owner, filter);
        Row row = checkReading(data, state, machine, face);
        if (state == State.DISCONNECTED) {
            require(row.removedCable != null, "missing cable location");
            if (face == ForgeDirection.WEST) {
                String expected = (machine.xCoord - 2) + " " + machine.yCoord + " " + machine.zCoord;
                require(expected.equals(row.removedCable.coordinates()), "wrong upstream location");
                System.out.println("GTIE PASS: terminal break location " + expected);
            }
            rejectEarlyUpdate();
            return data.power;
        }
        if (filter == null) {
            filter = data.request(TerminalQuery.of(row.x + " " + row.y + " " + row.z, State.NO_POWER));
        } else {
            require(data.sequence == 1 && state == State.NO_POWER, "filtered power event");
            System.out.println("GTIE PASS: coordinate and state query after four ticks, no intervening sends");
        }
        rejectEarlyUpdate();
        return data.power;
    }

    void rejectEarlyUpdate() {
        require(page(owner, filter) == null, "duplicate or early update");
    }

    void unload() {
        tile.onChunkUnload();
        owner.openContainer = owner.inventoryContainer;
        require(!container.canInteractWith(owner) && TerminalSession.open(owner, tile) == null, "terminal unload");
    }

    void checkRejoin() {
        require(tile.connected() && !container.canInteractWith(owner), "rejoin must revoke old window");
        session = TerminalSession.open(owner, tile);
        require(session != null, "reopen");
        owner.capabilities.allowEdit = false;
        require(!session.valid(owner), "lost edit permission");
        owner.capabilities.allowEdit = true;
        session = TerminalSession.open(owner, tile);
        double x = owner.posX, y = owner.posY, z = owner.posZ;
        owner.setPosition(tile.xCoord + 8.5, tile.yCoord + 0.5, tile.zCoord + 0.5);
        require(session != null && session.valid(owner), "eight blocks");
        owner.setPosition(tile.xCoord + 8.51, tile.yCoord + 0.5, tile.zCoord + 0.5);
        require(
            !session.valid(owner) && "gtie.terminal.denied".equals(TerminalSession.recovery(owner, tile)),
            "out of range");
        owner.setPosition(x, y, z);
        require(!session.valid(owner), "return cannot resurrect session");
        session = TerminalSession.open(owner, tile);
        require(session != null, "before controller unload");
    }

    void checkRevoked() {
        require(!session.valid(owner) && TerminalSession.open(owner, tile) == null, "controller unload");
        System.out
            .println("GTIE PASS: terminal container, ownership, cached EU, power loss, distance, unload and rejoin");
    }

    static void restart(BaseMetaTileEntity base, String mode) throws IOException {
        WorldServer world = (WorldServer) base.getWorld();
        EntityPlayerMP player = FakePlayerFactory.getMinecraft(world);
        MTEIndustrialController root = (MTEIndustrialController) base.getMetaTileEntity();
        int x = base.xCoord - 1, y = base.yCoord, z = base.zCoord;
        Path id = Paths.get("terminal.uuid");
        if ("save".equals(mode)) {
            ItemStack item = new ItemStack(GtieMod.terminal);
            require(
                world.blockExists(x, y, z) && world.isAirBlock(x, y, z)
                    && ((ItemBlock) item.getItem()).placeBlockAt(item, player, world, x, y, z, 1, 0.5F, 0.5F, 0.5F, 0),
                "terminal placement");
        }
        TerminalTile tile = (TerminalTile) NetworkTile.loadedAt(world, x, y, z, Kind.TERMINAL);
        require(tile != null && tile.ownedBy(player.getUniqueID()), "terminal owner");
        String expected = tile.nodeId()
            .toString();
        if ("save".equals(mode)) {
            require(root.configureTerminal(player.getUniqueID(), tile, false), "declare terminal");
            Files.write(id, expected.getBytes(StandardCharsets.UTF_8));
        } else {
            require(expected.equals(new String(Files.readAllBytes(id), StandardCharsets.UTF_8)), "terminal UUID");
            if ("migrate".equals(mode)) {
                require(
                    tile.network() == null && root.configureTerminal(player.getUniqueID(), tile, false),
                    "legacy terminal opt-in");
            }
            require(tile.connected(), "terminal restart");
            require(world.setBlockToAir(x, y, z), "terminal cleanup");
        }
        System.out.println("GTIE PASS: terminal " + mode);
    }

    private static void require(boolean ok, String test) {
        if (!ok) throw new AssertionError("GTIE terminal smoke: " + test);
    }
}
