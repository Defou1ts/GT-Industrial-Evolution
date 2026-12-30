package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.ControllerPower;
import com.gtie.domain.IndustrialNetwork.BindResult;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;

import gregtech.api.GregTechAPI;
import gregtech.api.covers.CoverPlacer;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicBatteryBuffer;
import gregtech.api.metatileentity.implementations.MTECable;
import gregtech.api.util.GTOreDictUnificator;

/** Real GT battery, buffer and one metre of copper. The MK I receives no test injections. */
final class PowerSmoke {

    // GT5 5.09.54.265. A discharge costs 134 EU for 132 stored. Stop just above the 1/3 threshold.
    private static final int CHARGE = 21 * 134;
    private static final int STORED = 21 * 132;
    private static final int OUTPUT = 128 + 2;
    private static final int DELIVERED = 128 - 2;

    private final WorldServer world;
    private final FakePlayer owner;
    private final BaseMetaTileEntity controller, source, host;
    private final MTEIndustrialController root;
    private final MTEBasicBatteryBuffer buffer;
    private final BaseMetaTileEntity earlyController;
    private final BaseMetaTileEntity earlySource;
    private final long[] tickNanos = new long[200];
    private Node sensor;
    private int packets, paid, stopped;
    private long previousEU;
    private boolean onCable, onReserve, restored;

    PowerSmoke(WorldServer world, BaseMetaTileEntity controller, FakePlayer owner) {
        this.world = world;
        this.owner = owner;
        this.controller = controller;
        root = (MTEIndustrialController) controller.getMetaTileEntity();
        source = (BaseMetaTileEntity) place(ItemList.Battery_Buffer_1by1_MV.get(1), 2, 0);
        source.setFrontFacing(ForgeDirection.WEST);
        buffer = (MTEBasicBatteryBuffer) source.getMetaTileEntity();
        host = (BaseMetaTileEntity) place(ItemList.Machine_MV_Macerator.get(1), 0, 1);
        // Wire a second line before either machine ticks. Leave it alone for the entire test.
        earlyController = (BaseMetaTileEntity) place(
            GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1),
            0,
            4);
        earlySource = (BaseMetaTileEntity) place(ItemList.Battery_Buffer_1by1_MV.get(1), 2, 4);
        earlySource.setFrontFacing(ForgeDirection.WEST);
        connect(4);
        earlySource.setInventorySlotContents(0, ItemList.Battery_RE_MV_Lithium.getWithCharge(1, CHARGE));
    }

    private TileEntity place(ItemStack stack, int dx, int dy) {
        int x = controller.xCoord + dx, y = controller.yCoord + dy, z = controller.zCoord;
        check(world.blockExists(x, y, z) && world.isAirBlock(x, y, z), "loaded empty position");
        check(
            ((ItemBlock) stack.getItem()).placeBlockAt(stack, owner, world, x, y, z, 1, 0.5F, 0.5F, 0.5F, 0),
            "placement");
        return world.getTileEntity(x, y, z);
    }

    private void prepare() {
        ItemStack item = new ItemStack(GtieMod.monitoringCover);
        CoverPlacer placer = CoverRegistry.getCoverPlacer(item);
        ForgeDirection face = ForgeDirection.DOWN;
        check(placer.isCoverPlaceable(face, item, host), "cover face");
        placer.placeCover(owner, item, host, face);
        Pos pos = new Pos(world.provider.dimensionId, host.xCoord, host.yCoord, host.zCoord);
        sensor = new GtTelemetryAdapter(world, owner.getUniqueID()).sensorAt(pos, face);
        check(sensor != null && root.bindSensor(owner.getUniqueID(), pos, face) == BindResult.BOUND, "bind sensor");
        check(
            source.getOutputVoltage() == 128 && source.getStoredEU() == 0 && buffer.getMinimumStoredEU() == 2048,
            "fresh MV buffer");
        ItemStack battery = ItemList.Battery_RE_MV_Lithium.getWithCharge(1, CHARGE);
        check(buffer.allowPutStack(source, 0, ForgeDirection.UP, battery), "MV battery");
        source.setInventorySlotContents(0, battery);
        check(buffer.getStoredEnergy()[0] == CHARGE, "initial battery charge");
    }

    private void connect(int dy) {
        BaseMetaPipeEntity pipe = (BaseMetaPipeEntity) place(
            GTOreDictUnificator.get(OrePrefixes.cableGt01, Materials.Copper, 1),
            1,
            dy);
        MTECable cable = (MTECable) pipe.getMetaTileEntity();
        check(
            cable.mCableLossPerMeter == GalleryRoute.LOSS && cable.mVoltage == GalleryRoute.VOLTAGE
                && cable.mAmperage == GalleryRoute.AMPS
                && cable.mCableLossPerMeter == 2
                && cable.mVoltage == 128
                && cable.mAmperage == 1,
            "1x copper");
        check(cable.connect(ForgeDirection.WEST) == 1 && cable.connect(ForgeDirection.EAST) == 1, "both cable ends");
    }

    boolean tick(int step) {
        check(step < tickNanos.length, "timeout at " + step);
        if (step == 0) prepare();
        // Forge posts ServerTickEvent.END after Minecraft has recorded the current tick.
        MinecraftServer server = MinecraftServer.getServer();
        tickNanos[step] = server.tickTimeArray[server.getTickCounter() % server.tickTimeArray.length];
        long stored = source.getStoredEU();
        long eu = controller.getStoredEU();
        Snapshot sample = root.sensorSnapshot(owner.getUniqueID(), sensor.id);
        check(sample != null, "missing sensor");
        if (step <= 21) {
            check(
                stored == step * 132 && buffer.getStoredEnergy()[0] == CHARGE - step * 2,
                "battery discharge at " + step);
            check(
                !controller.isActive() && eu == 0 && sample.state == State.NO_POWER && sample.reading == null,
                "power without cable");
            if (step == 21) connect(0);
            return false;
        }
        check(stored == buffer.getStoredEnergy()[0] && source.getOutputAmperage() == 1, "empty cell, one amp");
        long spent = STORED - packets * OUTPUT - stored;
        check(spent == 0 || spent == OUTPUT, "source debit " + spent);
        if (spent > 0) {
            check(packets != 3 || stopped >= 5, "transfer across gap");
            packets++;
        }
        // Either tile may tick first on a delivery tick. A full packet already in the MK I must pay.
        if (controller.isActive()) {
            paid++;
            check(
                sample.state == State.IDLE && sample.reading != null
                    && sample.tick == GtieMod.TELEMETRY.tick()
                    && sample.reading.storedEU == host.getStoredEU()
                    && sample.reading.capacityEU == host.getEUCapacity(),
                "fresh paid reading");
        } else {
            check(previousEU < 16 && sample.state == State.NO_POWER && sample.reading == null, "unsafe stop");
        }
        check(eu == packets * DELIVERED - paid * 16, "controller balance at " + step);
        ControllerPower flow = root.powerStatus(owner.getUniqueID());
        check(flow.hasFlow() && flow.receivedEU % DELIVERED == 0, "meter after copper loss");
        if (packets == 3 && flow.receivedEU == 378 && flow.spentEU == 48) onCable = true;
        if (onCable && packets == 3 && flow.receivedEU == 0 && flow.spentEU == 320 && controller.isActive())
            onReserve = true;
        if (onReserve && packets == 5 && flow.receivedEU == 252 && controller.isActive()) restored = true;
        previousEU = eu;
        if (packets == 3 && spent > 0) {
            check(world.setBlockToAir(controller.xCoord + 1, controller.yCoord, controller.zCoord), "remove cable");
        } else if (packets == 3 && !controller.isActive() && stopped < 5) {
            check(paid == 23 && eu == 10, "depleted balance");
            if (++stopped == 5) connect(0);
        } else if (packets == 5 && !controller.isActive()) {
            check(paid == 39 && eu == 6 && stored == 2122, "final balance");
            check(restored, "meter missed initial input, running on reserve or reconnection");
            System.out.println("GTIE PASS: meter 378 in / 48 spent, 0 / 320 running, 252 EU after recovery");
            long earlyEU = earlyController.getStoredEU();
            long earlyBuffer = earlySource.getStoredEU();
            check(
                earlyEU == 6 && earlyBuffer == 2122 && !earlyController.isActive(),
                "early copper connection, MK I " + earlyEU + ", buffer " + earlyBuffer);
            System.out.println("GTIE PASS: wired before first tick, 6 EU in MK I and 2122 EU in buffer");
            Arrays.sort(tickNanos, 1, step + 1);
            check(tickNanos[1] > 0, "missing server tick timings");
            System.out.println(
                "GTIE PASS: physical MV power, 2814 cell -> 2772 buffer, 5 x 130 -> 5 x 126 EU, "
                    + "23 + 16 paid ticks, 10/6 EU retained, NO_POWER and fresh recovery");
            System.out.println(
                "GTIE power: " + step
                    + " server ticks, ns p50 "
                    + tickNanos[(step + 1) / 2]
                    + ", p95 "
                    + tickNanos[(step * 95 + 99) / 100]);
            return true;
        }
        return false;
    }

    private void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(
            "GTIE power: " + reason
                + ", source "
                + source.getStoredEU()
                + ", packets "
                + packets
                + ", paid "
                + paid
                + ", MK I "
                + controller.getStoredEU());
    }
}
