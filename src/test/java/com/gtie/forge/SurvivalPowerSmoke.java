package com.gtie.forge;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;

import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicBatteryBuffer;

/** Integrated server only. Supply a finite cell after the client has seen the unpowered sensor. */
final class SurvivalPowerSmoke {

    static final boolean RECIPE = Boolean.getBoolean("gtie.survivalRecipe");
    static final boolean STALL = Boolean.getBoolean("gtie.survivalStall");
    static final int MACHINE_EU = STALL ? 1280 : RECIPE ? SurvivalRecipeSmoke.INITIAL : 128, MACHINE_CAPACITY = 8192;
    static final int PRECHARGE = STALL ? 960 : MACHINE_EU;
    private static final boolean LONG_RUN = SurvivalClientSmoke.REPAIR || STALL;
    // Leave time for passive BQ completion, replacement and a second terminal session.
    private static final int CHARGE = (LONG_RUN ? 72 : RECIPE ? 48 : 21) * 134;
    private static final int PACKETS = LONG_RUN ? 57 : RECIPE ? 32 : 5;
    static final int RECIPE_REMAINING = LONG_RUN ? 2094 : 2176;
    private static final int REMAINING = RECIPE ? RECIPE_REMAINING : 2122;

    private final EntityPlayerMP player;
    private Container window;
    private final UUID sensor;
    private final BaseMetaTileEntity controller, machine, buffer;
    private final MTEBasicBatteryBuffer source;
    private final SurvivalRecipeSmoke recipe;
    private int ticks, packets, paid, stopped;
    private long previous, previousCharge = CHARGE;

    SurvivalPowerSmoke(EntityPlayerMP player, BaseMetaTileEntity controller, BaseMetaTileEntity machine, UUID sensor) {
        this.player = player;
        this.window = player.openContainer;
        this.controller = controller;
        this.machine = machine;
        this.sensor = sensor;
        // A nonzero idle machine distinguishes missing telemetry from a genuine zero reading.
        check(
            machine.getStoredEU() == 0 && machine.getEUCapacity() == MACHINE_CAPACITY
                && machine.injectEnergyUnits(ForgeDirection.DOWN, 128, 1) == 1,
            "macerator input");
        recipe = RECIPE ? new SurvivalRecipeSmoke(machine) : null;
        World world = player.worldObj;
        int x = controller.xCoord - 1, y = controller.yCoord, z = controller.zCoord;
        ItemStack supply = ItemList.Battery_Buffer_1by1_MV.get(1);
        check(
            world.blockExists(x, y, z) && world.isAirBlock(x, y, z)
                && ((ItemBlock) supply.getItem()).placeBlockAt(supply, player, world, x, y, z, 1, 0.5F, 0.5F, 0.5F, 0),
            "buffer placement");
        buffer = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        buffer.setFrontFacing(ForgeDirection.EAST);
        source = (MTEBasicBatteryBuffer) buffer.getMetaTileEntity();
    }

    void reopened() {
        window = player.openContainer;
    }

    boolean tick(SurvivalStaleSmoke stale, SurvivalRepairSmoke repair) {
        check(++ticks < (LONG_RUN ? 560 : RECIPE ? 360 : 120), "timeout");
        if (repair == null || !repair.changingWindow()) {
            check(player.openContainer == window && window.canInteractWith(player), "same authorized terminal");
        }
        // Leave the stall profile 64 EU below the recipe check until the owner sees the input.
        int remaining = PRECHARGE - ticks * 128;
        if (remaining > 0) {
            check(
                machine.getStoredEU() == ticks * 128 && !machine.isActive()
                    && machine.injectEnergyUnits(ForgeDirection.DOWN, Math.min(128, remaining), 1) == 1,
                "macerator precharge");
            return false;
        }
        if (remaining > -128) {
            check(
                !controller.isActive() && controller.getStoredEU() == 0
                    && buffer.getStoredEU() == 0
                    && buffer.getOutputVoltage() == 128,
                "cold circuit");
            ItemStack cell = ItemList.Battery_RE_MV_Lithium.getWithCharge(1, CHARGE);
            check(source.allowPutStack(buffer, 0, ForgeDirection.UP, cell), "MV lithium cell");
            buffer.setInventorySlotContents(0, cell);
            check(source.getStoredEnergy()[0] == CHARGE, "initial charge");
        }

        // The two tiles can tick in either order. Count each full packet and every debit exactly once.
        boolean active = controller.isActive();
        long stored = controller.getStoredEU();
        long received = stored - previous + (active ? 16 : 0);
        check(received == 0 || received == 128, "MV input and debit");
        if (received != 0) check(++packets <= PACKETS, "excess packets");

        // GT5 spends 134 EU per cell discharge to store 132 EU, then 130 EU per direct 128 V packet.
        long bufferEU = buffer.getStoredEU();
        long charge = source.getStoredEnergy()[0] - bufferEU;
        check(charge >= 0 && (previousCharge == charge || previousCharge - charge == 134), "cell discharge");
        check(bufferEU == (CHARGE - charge) / 134 * 132 - packets * 130L, "buffer balance");
        previousCharge = charge;
        Snapshot sample = ((MTEIndustrialController) controller.getMetaTileEntity())
            .sensorSnapshot(player.getUniqueID(), sensor);
        if (active) {
            check(++paid <= PACKETS * 8 && stopped == 0, "unexpected active tick");
            if (stale != null && stale.deferred()) {
                stale.checkDeferred(sample, machine);
            } else if (repair != null && repair.expansion != null) {
                repair.expansion.tick();
            } else if (repair == null || !repair.disconnected(sample)) {
                check(
                    sample != null && sample.reading != null
                        && sample.state
                            == (machine.isActive() && !sample.reading.energyStall ? State.ACTIVE : State.IDLE)
                        && sample.tick == GtieMod.TELEMETRY.tick()
                        && sample.reading.storedEU == machine.getStoredEU()
                        && sample.reading.capacityEU == machine.getEUCapacity(),
                    "fresh paid reading");
                if (stale != null) stale.afterFresh(paid, sample);
                if (repair != null) repair.afterFresh(sample, player, controller);
            }
        } else {
            check(
                previous < 16 && sample != null && sample.state == State.NO_POWER && sample.reading == null,
                "missed debit or stale reading");
            if (paid > 0) stopped++;
        }
        if (recipe != null) recipe.tick(paid, sample);
        else check(machine.getStoredEU() == MACHINE_EU && !machine.isActive(), "idle macerator balance");
        previous = stored;
        if (stopped < 5) return false;
        check(
            packets == PACKETS && paid == PACKETS * 8
                && stored == 0
                && bufferEU == REMAINING
                && charge == 0
                && ItemList.Battery_RE_MV_Lithium.isStackEqual(buffer.getStackInSlot(0), false, true)
                && buffer.getStackInSlot(0).stackSize == 1,
            "final circuit balance");
        System.out.println(
            "GTIE Survival: " + packets
                + " MV packets, "
                + paid
                + " paid ticks, empty MK I and "
                + bufferEU
                + " EU in buffer");
        return true;
    }

    private void check(boolean valid, String message) {
        if (!valid) throw new AssertionError("GTIE Survival power tick " + ticks + ": " + message);
    }
}
