package com.gtie.forge;

import java.io.IOException;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.MinecraftException;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Preserve the real placed blocks but simulate a registry one replacement behind the chunks. */
final class StaleLinkSmoke {

    private final WorldServer world;
    private final IndustrialNetwork network;
    private final BaseMetaTileEntity controller;
    private final FakePlayer player;
    private final NetworkTile cable, terminal;
    private final Node oldCable, oldTerminal;
    private String message;
    private int ticks;

    StaleLinkSmoke(WorldServer world, BaseMetaTileEntity controller, IndustrialNetwork network) throws IOException {
        this.world = world;
        this.controller = controller;
        this.network = network;
        player = new FakePlayer(
            world,
            FakePlayerFactory.getMinecraft(world)
                .getGameProfile()) {

            @Override
            public void addChatComponentMessage(IChatComponent text) {
                if (text instanceof ChatComponentTranslation) message = ((ChatComponentTranslation) text).getKey();
            }
        };
        player.inventory.mainInventory[player.inventory.currentItem] = new ItemStack(GtieMod.configurationTool);
        Pos p = network.controllerPosition();
        player.setPosition(p.x + 0.5, p.y + 1, p.z + 0.5);
        cable = NetworkTile.loadedAt(world, p.x, p.y + 1, p.z, Kind.CABLE);
        terminal = NetworkTile.loadedAt(world, p.x - 1, p.y, p.z, Kind.TERMINAL);
        oldCable = stale(cable);
        oldTerminal = stale(terminal);
        try {
            world.saveAllChunks(true, null);
        } catch (MinecraftException failure) {
            throw new IOException(failure);
        }
        NetworkSavedData saved = (NetworkSavedData) new MapStorage(world.getSaveHandler())
            .loadData(NetworkSavedData.class, NetworkSavedData.KEY);
        check(
            saved.registry()
                .find(network.owner(), oldCable) != null
                && saved.registry()
                    .find(network.owner(), oldTerminal) != null,
            "first world save");
    }

    private Node stale(NetworkTile tile) {
        check(tile.unbind(network.owner(), network), "release test link");
        Node old = new Node(UUID.randomUUID(), tile.node().kind, tile.node().pos, tile.node().faces);
        network.bind(network.owner(), old);
        return old;
    }

    boolean tick() {
        check(!controller.isActive() && controller.getStoredEU() == 8176, "unexpected debit");
        if (ticks++ % 4 != 0) return false;
        int step = ticks / 4;
        if (step == 0) click(network.controllerPosition(), false, "selected");
        else if (step == 4) {
            click(cable.node().pos, true, "replacement_cancelled");
            check(cable.connected() && network.node(oldTerminal.id) == oldTerminal, "missed terminal confirmation");
        } else if (step <= 6) {
            NetworkTile tile = step <= 2 ? cable : terminal;
            Node old = step <= 2 ? oldCable : oldTerminal;
            boolean confirm = step % 2 == 0;
            click(tile.node().pos, confirm, confirm ? "replaced" : "replace_offline");
            if (confirm) check(
                tile.connected() && network.node(old.id) == null
                    && tile.node()
                        .matches(network.node(tile.nodeId())),
                "new live identity");
            else check(!tile.connected() && network.node(old.id) == old && !network.isLoaded(old.id), "preview");
        } else {
            check(
                network.boundNodes()
                    .size() == 5 && cable.connected()
                    && terminal.connected(),
                "membership");
            System.out.println("GTIE PASS: owner confirmed stale cable and terminal, five declarations, 8176 EU");
            return true;
        }
        return false;
    }

    private void click(Pos p, boolean sneak, String expected) {
        message = null;
        player.setSneaking(sneak);
        ItemStack held = player.getHeldItem();
        boolean handled = player.theItemInWorldManager
            .activateBlockOrUseItem(player, world, held, p.x, p.y, p.z, 1, 0.5F, 1, 0.5F);
        check(handled && ("gtie.tool." + expected).equals(message), expected + " got " + message);
        check(ItemStack.areItemStacksEqual(new ItemStack(GtieMod.configurationTool), player.getHeldItem()), "tool");
    }

    private static void check(boolean result, String step) {
        if (!result) throw new AssertionError("GTIE stale link: " + step);
    }
}
