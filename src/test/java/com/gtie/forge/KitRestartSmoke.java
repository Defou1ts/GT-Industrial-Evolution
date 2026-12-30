package com.gtie.forge;

import java.io.IOException;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.NetworkRegistry;
import com.gtie.forge.KitDeploymentSmoke.Player;
import com.mojang.authlib.GameProfile;

import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicBatteryBuffer;

/** Reopen a deployed kit. Only the lithium cell is replaced. No tool, packet injection or direct binding. */
final class KitRestartSmoke {

    private static final int INITIAL = KitDeploymentSmoke.REMAINING;
    private static final int CHARGE = 134, STORED = INITIAL + 132, FINAL = STORED - 130;
    private static final int OPEN = 25, SWAP = OPEN + TerminalSession.INTERVAL;
    private final RecipeSmoke kit;
    private final Player owner, visitor;
    private final BaseMetaTileEntity host, controller, buffer;
    private final MTEIndustrialController root;
    private final MTEBasicBatteryBuffer source;
    private final DataCableTile cable;
    private final TerminalTile terminal;
    private final NetworkRegistry registry;
    private final IndustrialNetwork network;
    private final Node sensor;
    private TerminalSmoke screen;
    private int ticks, paid, stopped, livePages;
    private long previousEU;

    KitRestartSmoke(WorldServer world) throws IOException {
        kit = new RecipeSmoke(world, RecipeSmoke.Mode.DEPLOYED);
        host = kit.deployedHost();
        int x = host.xCoord, y = host.yCoord, z = host.zCoord;
        owner = new Player(
            world,
            FakePlayerFactory.getMinecraft(world)
                .getGameProfile());
        visitor = new Player(world, new GameProfile(UUID.randomUUID(), "GTIE-Visitor"));
        owner.setPosition(x - 1.5, y, z + 1.5);
        visitor.setPosition(owner.posX, owner.posY, owner.posZ);
        UUID actor = owner.getUniqueID();
        controller = (BaseMetaTileEntity) GtTelemetryAdapter.ownedMachine(world, new Pos(0, x, y, z + 2), actor);
        buffer = (BaseMetaTileEntity) GtTelemetryAdapter.ownedMachine(world, new Pos(0, x + 1, y, z + 2), actor);
        check(
            controller != null && controller.getMetaTileEntity() instanceof MTEIndustrialController
                && buffer != null
                && buffer.getMetaTileEntity() instanceof MTEBasicBatteryBuffer
                && buffer.getFrontFacing() == ForgeDirection.WEST
                && buffer.getOutputVoltage() == 128
                && buffer.getSizeInventory() == 1,
            "original MK I and adjacent MV buffer");
        root = (MTEIndustrialController) controller.getMetaTileEntity();
        source = (MTEBasicBatteryBuffer) buffer.getMetaTileEntity();
        cable = DataCableTile.loadedAt(world, x, y, z + 1);
        terminal = (TerminalTile) NetworkTile.loadedAt(world, x - 1, y, z + 2, Kind.TERMINAL);
        sensor = new GtTelemetryAdapter(world, actor).sensorAt(new Pos(0, x, y, z), ForgeDirection.SOUTH);
        check(
            cable != null && cable.ownedBy(actor) && terminal != null && terminal.ownedBy(actor) && sensor != null,
            "owned endpoints");

        // Compare independently saved tiles to the offline registry before GT can activate a root.
        registry = NetworkSavedData.get(world);
        check(
            registry != null && registry.networks()
                .size() == 1,
            "one saved network");
        network = registry.networks()
            .iterator()
            .next();
        checkMembers(false);
        Snapshot cold = network.snapshot(sensor.id, GtieMod.TELEMETRY.tick());
        check(
            cold.state == State.UNLOADED && cold.reading == null
                && controller.getInputAmperage() == 0
                && !cable.connected()
                && !terminal.connected()
                && TerminalSession.open(owner, terminal) == null,
            "live state survived shutdown");
        checkUnpowered();
        System.out.println("GTIE PASS: cold kit, four matching offline nodes, empty MK I, no session or reading");
    }

    private void checkMembers(boolean live) {
        check(
            registry.networks()
                .size() == 1
                && network.boundNodes()
                    .size() == 4,
            "unexpected membership");
        member(new Node(ControllerSmoke.identity(controller), Kind.CONTROLLER, position(controller), 63), live);
        member(new Node(cable.nodeId(), Kind.CABLE, position(cable), 63), live);
        member(new Node(terminal.nodeId(), Kind.TERMINAL, position(terminal), 63), live);
        member(sensor, live);
        if (live) check(
            root.serves(network) && cable.connected() && terminal.connected() && network.connected(sensor.id),
            "automatic rejoin");
    }

    private static Pos position(TileEntity tile) {
        return new Pos(tile.getWorldObj().provider.dimensionId, tile.xCoord, tile.yCoord, tile.zCoord);
    }

    private void member(Node node, boolean live) {
        check(
            registry.find(owner.getUniqueID(), node) == network && network.isLoaded(node.id) == live,
            "saved identity or load state " + node.kind);
    }

    private void checkUnpowered() {
        check(
            !controller.isActive() && controller.getStoredEU() == 0
                && buffer.getStoredEU() == INITIAL
                && source.getStoredEnergy()[0] == INITIAL,
            "unexpected power before replacement");
    }

    private void replaceCell() {
        ItemStack cell = buffer.getStackInSlot(0);
        check(
            ItemList.Battery_RE_MV_Lithium.isStackEqual(cell, false, true) && cell.stackSize == 1
                && source.allowPullStack(buffer, 0, ForgeDirection.UP, cell),
            "spent lithium cell");
        ItemStack spent = buffer.decrStackSize(0, 1);
        check(spent != null && spent.stackSize == 1 && buffer.getStackInSlot(0) == null, "extract spent cell");
        owner.inventory.setInventorySlotContents(0, spent);
        ItemStack charged = ItemList.Battery_RE_MV_Lithium.getWithCharge(1, CHARGE);
        check(source.allowPutStack(buffer, 0, ForgeDirection.UP, charged), "replacement cell");
        buffer.setInventorySlotContents(0, charged);
        check(source.getStoredEnergy()[0] == INITIAL + CHARGE, "replacement charge");
    }

    boolean tick() throws IOException {
        check(++ticks < 80, "timeout");
        if (ticks <= SWAP) checkUnpowered();
        if (ticks < OPEN) return false;
        if (ticks == OPEN) {
            checkMembers(true);
            screen = new TerminalSmoke(owner, visitor, terminal);
        }
        boolean active = controller.isActive();
        if (active) check(++paid <= 8 && stopped == 0, "unexpected active tick");
        else if (paid != 0) stopped++;
        State state = active ? State.IDLE : State.NO_POWER;
        Snapshot sample = root.sensorSnapshot(owner.getUniqueID(), sensor.id);
        check(
            sample != null && sample.state == state
                && root.sensorSnapshot(visitor.getUniqueID(), sensor.id) == null
                && TerminalSession.open(visitor, terminal) == null,
            "owner-only " + state);
        if (active) {
            check(
                sample.tick == GtieMod.TELEMETRY.tick() && sample.reading != null
                    && sample.reading.storedEU == host.getStoredEU()
                    && sample.reading.capacityEU == host.getEUCapacity(),
                "fresh Assembler reading");
        } else check(sample.reading == null, "stale reading");
        if ((ticks - OPEN) % TerminalSession.INTERVAL == 0) {
            screen.checkUnfilteredPage(state, host, ForgeDirection.SOUTH);
            if (active) livePages++;
        } else screen.rejectEarlyUpdate();
        if (ticks == SWAP) replaceCell();
        if (ticks <= SWAP) return false;

        // One 134 EU discharge adds 132 EU. A single 128 V packet costs the buffer 130 EU.
        // The MK I can start paying on the delivery tick or the next tick, depending on tile order.
        long stored = buffer.getStoredEU();
        check((stored == STORED || stored == FINAL) && source.getStoredEnergy()[0] == stored, "cell discharge");
        check(active || previousEU < 16, "missed debit");
        previousEU = controller.getStoredEU();
        check(previousEU == (stored == FINAL ? 128 : 0) - paid * 16, "packet balance");
        if (stopped < 5) return false;
        check(
            paid == 8 && livePages == 2 && stored == FINAL && controller.getStoredEU() == 0,
            "eight paid ticks, two live pages and safe stop");
        ItemStack spent = owner.getHeldItem();
        check(
            spent != null && spent.stackSize == 1 && ItemStack.areItemStacksEqual(spent, buffer.getStackInSlot(0)),
            "two spent cells");
        checkMembers(true);
        check(
            kit.deployedHost() == GtTelemetryAdapter.ownedMachine(host.getWorld(), sensor.pos, owner.getUniqueID()),
            "original assembler");
        System.out.println(
            "GTIE PASS: restarted kit, automatic rejoin, owner-only terminal, " + host
                .getStoredEU() + " Assembler EU, 8 paid ticks, " + stored + " buffer EU, safe stop at " + ticks);
        return true;
    }

    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError("GTIE kit restart tick " + ticks + ": " + message);
    }
}
