package com.gtie.forge;

import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Two breaks on the restored vertical branch. Only the physical one reaches the owner's display. */
final class RepairSmoke {

    private final WorldServer world;
    private final FakePlayer player, stranger;
    private final TerminalTile terminal;
    private final MTEIndustrialController root;
    private final BaseMetaTileEntity machine;
    private final Pos cable;
    private final UUID original, sensor;
    private DataCableTile near;
    private TerminalSmoke window;
    private byte[] idle;
    private int step;
    private long rebound = -1;

    RepairSmoke(FakePlayer player, FakePlayer stranger, TerminalTile terminal, BaseMetaTileEntity controller,
        BaseMetaTileEntity machine) {
        this.player = player;
        this.stranger = stranger;
        this.terminal = terminal;
        this.machine = machine;
        world = (WorldServer) controller.getWorld();
        root = (MTEIndustrialController) controller.getMetaTileEntity();
        cable = new Pos(player.dimension, controller.xCoord, controller.yCoord + 1, controller.zCoord);
        near = CableSmoke.cable(world, cable);
        original = near.nodeId();
        sensor = ((MonitoringCover) machine.getCoverAtSide(ForgeDirection.DOWN)).nodeId();
        require(near.connected() && player.getHeldItem() == null, "restored branch and empty hand");
        player.inventory.mainInventory[player.inventory.currentItem] = new ItemStack(GtieMod.configurationTool);
    }

    UUID originalId(DataCableTile current) {
        require(current == near && !original.equals(current.nodeId()), "lost replacement identity");
        return original;
    }

    boolean tick() {
        switch (++step) {
            case 1:
                click(cable.y - 1, false);
                break;
            case 5:
                expect(State.IDLE);
                window = new TerminalSmoke(player, stranger, terminal);
                TerminalProtocol all = window.page(player, null);
                require(all != null && all.page.total == 1 && all.page.rows.get(0).state == State.IDLE, "initial row");
                idle = all.request(TerminalQuery.of("", State.IDLE));
                click(cable.y, true);
                require(!near.connected(), "tool unbind");
                break;
            case 9:
                expect(State.DISCONNECTED);
                TerminalProtocol hidden = window.page(player, idle);
                require(hidden != null && hidden.sequence == 1 && hidden.page.total == 0, "hidden split");
                player.openContainer = player.inventoryContainer;
                click(cable.y, false);
                expect(State.WAITING);
                break;
            case 13:
                expect(State.IDLE);
                CableSmoke.remove(world, cable, near);
                break;
            case 14:
                expect(State.DISCONNECTED);
                window = new TerminalSmoke(player, stranger, terminal);
                window.checkPage(State.DISCONNECTED, machine, ForgeDirection.DOWN);
                player.openContainer = player.inventoryContainer;
                break;
            case 15:
                near = CableSmoke.place(world, player, cable);
                require(!near.connected() && !original.equals(near.nodeId()), "unbound replacement");
                break;
            case 17:
                expect(State.DISCONNECTED);
                click(cable.y, false);
                expect(State.WAITING);
                rebound = GtieMod.TELEMETRY.tick();
                player.inventory.mainInventory[player.inventory.currentItem] = null;
                break;
            case 21:
                expect(State.IDLE);
                return true;
            default:
                break;
        }
        return false;
    }

    boolean recovered() {
        if (rebound < 0 || GtieMod.TELEMETRY.tick() <= rebound) return false;
        expect(State.IDLE);
        return true;
    }

    private void expect(State expected) {
        Snapshot sample = root.sensorSnapshot(player.getUniqueID(), sensor);
        require(sample != null && sample.state == expected, "expected " + expected + " at step " + step);
        if (expected == State.IDLE) {
            require(
                sample.tick == GtieMod.TELEMETRY.tick() && sample.tick > rebound
                    && sample.reading != null
                    && sample.reading.storedEU == machine.getStoredEU()
                    && sample.reading.capacityEU == machine.getEUCapacity(),
                "fresh reading from original sensor");
        } else require(sample.reading == null, "stale EU");
    }

    private void click(int y, boolean sneak) {
        player.setSneaking(sneak);
        ItemStack stack = player.getHeldItem();
        require(
            player.theItemInWorldManager.activateBlockOrUseItem(
                player,
                world,
                stack,
                cable.x,
                y,
                cable.z,
                ForgeDirection.EAST.ordinal(),
                1,
                0.5F,
                0.5F),
            "configuration tool");
        player.inventory.mainInventory[player.inventory.currentItem] = stack.copy();
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError("GTIE cable repair: " + message);
    }
}
