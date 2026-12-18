package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.check;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.screen.ModularContainer;
import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.BindResult;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalProtocol;

import gregtech.api.covers.CoverPlacer;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Integrated server only. Extend the player's network without replacing the open terminal. */
final class SurvivalPageNetwork {

    private final EntityPlayerMP player;
    private final Container window;
    private final World world;
    private final UUID owner;
    private final BaseMetaTileEntity base;
    private final MTEIndustrialController root;
    private final TerminalTile terminal;
    private final IndustrialNetwork network;
    private final BaseMetaTileEntity[] hosts = new BaseMetaTileEntity[16];
    private int ticks;
    private boolean refilled, disabled;

    SurvivalPageNetwork(EntityPlayerMP player, BaseMetaTileEntity base, TerminalTile terminal) {
        this.player = player;
        window = player.openContainer;
        world = player.worldObj;
        owner = player.getUniqueID();
        this.base = base;
        root = (MTEIndustrialController) base.getMetaTileEntity();
        this.terminal = terminal;
        network = terminal.network();
    }

    void checkWindow() {
        check(
            player.openContainer == window && window.canInteractWith(player)
                && window.inventorySlots.isEmpty()
                && terminal.network() == network
                && terminal.ownedBy(owner)
                && root.serves(network)
                && network.canEdit(owner),
            "same owner, network and open server terminal");
    }

    void withholdPowerPage() {
        TerminalSession session = ((TerminalUI.Opening) ((ModularContainer) window).getGuiData()).session;
        long tick = GtieMod.TELEMETRY.tick();
        if (!session.due(tick)) return;
        session.send(player, tick, null, bytes -> {
            TerminalProtocol view = TerminalProtocol.decode(bytes);
            check(
                view != null && view.sequence == 2
                    && view.page.index == 1
                    && view.page.rows.get(0).state == State.NO_POWER
                    && view.controller != null,
                "withheld power page");
        });
        check(!session.due(tick), "withheld update used its normal slot");
    }

    boolean tick(SurvivalPagesSmoke pages) {
        checkWindow();
        // One topology edit per tick. Give GT time to initialize the last host before placing covers.
        // Align the first packet with the next page, after this tick's controller debit.
        if (ticks == 45) {
            if (!pages.readyForPower) return false;
            // Hold each state until the open terminal has received an update for the same NO_POWER row.
            if (!disabled) {
                base.disableWorking();
                disabled = true;
                return false;
            }
            if (!pages.sawDisabled) return false;
            if (!base.isAllowedToWork()) {
                base.enableWorking();
                return false;
            }
            if (!pages.sawEnabled) return false;
            TerminalSession session = ((TerminalUI.Opening) ((ModularContainer) window).getGuiData()).session;
            if (!session.due(GtieMod.TELEMETRY.tick() + 1)) return false;
        }
        int step = ticks++;
        if (step < hosts.length) extend(step);
        // Bind the upper machine closest to the terminal last. It starts on page two with no EU.
        int last = 1;
        int index = step - 25;
        if (index >= 0 && index < hosts.length - 1) connect(index < last ? index : index + 1);
        if (index == hosts.length - 1) install(hosts[last], ForgeDirection.NORTH);
        if (pages.readyForRefill && !refilled) {
            check(
                hosts[last].getStoredEU() == 0 && hosts[last].injectEnergyUnits(ForgeDirection.DOWN, 128, 1) == 1
                    && hosts[last].getStoredEU() == 128,
                "one MV packet into the last idle machine");
            refilled = true;
        }
        int elapsed = step - 45;
        if (elapsed < 0) return false;

        // At 8064 EU, admit one EU, then realign the balance and admit a full MV packet at the same threshold.
        if (elapsed == 72) check(base.getStoredEU() == 8064 && base.getInputAmperage() == 1, "room for MV");
        int voltage = elapsed < 72 || elapsed == 74 ? 128 : elapsed == 72 ? 1 : elapsed == 73 ? 31 : 0;
        if (voltage > 0) check(base.injectEnergyUnits(ForgeDirection.DOWN, voltage, 1) == 1, "controller input");
        if (elapsed == 72) check(base.getStoredEU() == 8065 && base.getInputAmperage() == 0, "one EU short of MV");
        int supplied = Math.min(72, elapsed + 1) * 128 + (elapsed >= 72 ? 1 : 0)
            + (elapsed >= 73 ? 31 : 0)
            + (elapsed >= 74 ? 128 : 0);
        int paid = Math.min(586, elapsed);
        check(
            base.getStoredEU() == supplied - paid * 16 && base.isActive() == (elapsed > 0 && elapsed <= 586),
            "page fixture controller balance");
        if (elapsed == 16) {
            GtTelemetryAdapter adapter = new GtTelemetryAdapter(world, owner);
            check(
                network.boundNodes()
                    .size() == 36 && network.sensorCount() == 17
                    && network.hasReportingMachines(
                        owner,
                        GtieMod.TELEMETRY.tick(),
                        17,
                        sensor -> adapter.verified(network, sensor) != null),
                "17 verified reporting machines");
            System.out.println("GTIE Survival: 17 live sensors on 17 owned MV macerators");
        }
        return elapsed >= 591;
    }

    void extend(int index) {
        // A second level, directly above the player's cable and host, running east.
        int x = base.xCoord + 1 + index, y = base.yCoord + 1, z = base.zCoord;
        cable(x, y, z);
        place(ItemList.Machine_MV_Macerator.get(1L), x, y, z + 1);
        hosts[index] = (BaseMetaTileEntity) world.getTileEntity(x, y, z + 1);
        hosts[index].setFrontFacing(ForgeDirection.SOUTH);
    }

    private void cable(int x, int y, int z) {
        place(new ItemStack(GtieMod.dataCable), x, y, z);
        check(root.bindCable(owner, new Pos(0, x, y, z)), "extend cable");
    }

    void extendWest(int offset) {
        cable(base.xCoord, base.yCoord + 1, base.zCoord + offset);
    }

    void duplicateFace() {
        install(hosts[0], ForgeDirection.WEST);
    }

    void connect(int index) {
        BaseMetaTileEntity host = hosts[index];
        install(host, ForgeDirection.NORTH);
        check(host.injectEnergyUnits(ForgeDirection.DOWN, 128, 1) == 1, "idle host energy");
    }

    private void place(ItemStack stack, int x, int y, int z) {
        check(
            world.blockExists(x, y, z) && world.isAirBlock(x, y, z)
                && ((ItemBlock) stack.getItem()).placeBlockAt(stack, player, world, x, y, z, 1, 0.5F, 0.5F, 0.5F, 0),
            "expand in loaded air");
    }

    private void install(BaseMetaTileEntity host, ForgeDirection face) {
        ItemStack item = new ItemStack(GtieMod.monitoringCover);
        CoverPlacer placer = CoverRegistry.getCoverPlacer(item);
        check(placer.isCoverPlaceable(face, item, host), "free " + face + " face");
        placer.placeCover(player, item, host, face);
        check(
            root.bindSensor(owner, new Pos(0, host.xCoord, host.yCoord, host.zCoord), face) == BindResult.BOUND,
            "bind monitoring cover");
    }
}
