package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTECable;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;

/** Check the actual tool messages against packet, storage and recipe deltas on a shared copper cable. */
final class ControllerLineSmoke {

    private final WorldServer world;
    private final int x, y, z;
    private final ToolSmoke.Tester player;
    private final BaseMetaTileEntity source, controller, bender;
    private final MTEBasicMachine machine;
    private int time, progress, rate;
    private long charge, reserve, ctrlCharge;
    private final MTECable far;

    ControllerLineSmoke(WorldServer world, int x, int y, int z, ItemStack mk1, boolean split) {
        this.world = world;
        this.x = (x & ~15) + 7;
        this.y = y;
        this.z = (z & ~15) + (split ? 12 : 7);
        player = new ToolSmoke.Tester(world, "MixedLine");
        player.setPosition(this.x + .5, y + 1, this.z + .5);
        player.setSneaking(true);
        source = (BaseMetaTileEntity) place(ItemList.Battery_Buffer_2by2_MV.get(1), -1, 0);
        source.setFrontFacing(EAST);
        for (int i = 0; i < 2; i++) source.setInventorySlotContents(i, ItemList.Battery_RE_MV_Lithium.get(1));
        controller = (BaseMetaTileEntity) place(mk1, 0, -1);
        bender = (BaseMetaTileEntity) place(ItemList.Machine_MV_Bender.get(1), split ? 2 : 1, 0);
        machine = (MTEBasicMachine) bender.getMetaTileEntity();
        require(machine.setMainFacing(EAST), "face");
        far = split ? copper(1) : null;
        MTECable cable = copper(0);
        for (ForgeDirection side : new ForgeDirection[] { NORTH, EAST, WEST })
            require(cable.connect(side) == 1, "connect " + side);
        if (split) require(far.isConnectedAtSide(WEST) && far.connect(EAST) == 1, "far cable");
    }

    private MTECable copper(int dx) {
        BaseMetaPipeEntity pipe = (BaseMetaPipeEntity) place(
            GTOreDictUnificator.get(OrePrefixes.cableGt04, Materials.Copper, 1),
            dx,
            0);
        return (MTECable) pipe.getMetaTileEntity();
    }

    private TileEntity place(ItemStack stack, int dx, int dz) {
        require(
            world.isAirBlock(x + dx, y, z + dz) && ((ItemBlock) stack.getItem())
                .placeBlockAt(stack, player, world, x + dx, y, z + dz, 1, .5F, 1, .5F, 0),
            "place " + dx + "/" + dz);
        return world.getTileEntity(x + dx, y, z + dz);
    }

    private void click(int dx, String key) {
        require(
            player.theItemInWorldManager
                .activateBlockOrUseItem(player, world, player.getHeldItem(), x + dx, y, z, 1, .5F, 1, .5F)
                && key.equals(player.lastMessage()),
            "click " + player.lastMessage());
    }

    boolean tick() {
        time++;
        if (time == 42 || time == 90 || time == 113)
            click(far != null && time == 90 ? 1 : 0, far == null ? "gtie.meter.start" : "gtie.meter.start_pair");
        // The 2x2 buffer retains 8192 EU. Two packets above that floor pay the first window.
        if (time == 43) require(source.setStoredEU(8452), "two test packets");
        if (time == 63) {
            int input = far == null ? 126 : 124;
            long loss = 260 - input - 126;
            if (far != null) require(player.matchesSplit(126, 124) && player.matchesPath(4, 4, 2), "short split");
            require(
                controller.getStoredEU() == 14 && !controller.isActive()
                    && bender.getStoredEU() == input
                    && player.matchesController(112, 13)
                    && player.matchesMeter(0, 0, 112 + loss, 260, -14L - input, loss),
                "shortage " + player.lastMessage() + " " + controller.getStoredEU() + "/" + bender.getStoredEU());
            require(source.setStoredEU(19500), "restore supply");
        }
        if (time == 85) {
            require(controller.isActive(), "power returned");
            bender.setInventorySlotContents(machine.getCircuitSlot(), GTUtility.getIntegratedCircuit(1));
            bender.setInventorySlotContents(
                machine.getInputSlot(),
                GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Steel, 1));
        }
        if (time == 91) {
            charge = source.getStoredEU();
            ctrlCharge = controller.getStoredEU();
            reserve = ctrlCharge + bender.getStoredEU();
            progress = machine.mProgresstime;
            rate = machine.mEUt;
            require(progress > 0 && rate > 0, "running Bender");
        }
        if (time == 111) {
            long sent = charge - source.getStoredEU();
            long released = reserve - controller.getStoredEU() - bender.getStoredEU();
            long paid = (machine.mProgresstime - progress) * (long) rate;
            long lost = sent / 130 * 4;
            if (far != null) {
                long local = 320 + controller.getStoredEU() - ctrlCharge;
                long remote = paid + bender.getStoredEU() - (reserve - ctrlCharge);
                require(
                    local > 0 && remote > 0
                        && local % 126 == 0
                        && remote % 124 == 0
                        && player.matchesSplit(local, remote)
                        && player.matchesPath(sent / 130 * 2, sent / 130 * 2, remote / 124 * 2),
                    "split by end");
                lost += remote / 124 * 2;
                System.out.println("GTIE E1e received near " + local + " far " + remote);
            }
            require(
                sent > 0 && sent % 130 == 0
                    && paid == 20L * rate
                    && sent + released == paid + 320 + lost
                    && player.matchesController(320, 0)
                    && player.matchesMeter(0, paid, sent + released, sent, released, lost),
                "recovery " + player.lastMessage() + " " + sent + "/" + released + "/" + paid);
            System.out.println(
                (far == null ? "GTIE E1d buffer " : "GTIE E1e buffer ") + sent
                    + ", recipes "
                    + paid
                    + ", MK I 320, reserve "
                    + released
                    + ", loss "
                    + lost);
        }
        if (time == 116) controller.disableWorking();
        if (time == 117) require("gtie.meter.unknown".equals(player.lastMessage()), "disabled controller");
        if (far != null && time == 119) {
            controller.enableWorking();
            BaseMetaTileEntity opposite = (BaseMetaTileEntity) place(ItemList.Battery_Buffer_1by1_MV.get(1), 1, 1);
            opposite.setFrontFacing(NORTH);
            require(far.connect(ForgeDirection.SOUTH) == 1, "add second source");
        }
        if (far != null && time == 147) click(0, "gtie.meter.unknown");
        if (far != null && time == 153) click(1, "gtie.meter.unknown");
        if (time < 155) return false;
        require(
            player.meterReports == 2 && ItemStack.areItemStacksEqual(
                machine.getStackInSlot(machine.getOutputSlot()),
                GTOreDictUnificator.get(OrePrefixes.plate, Materials.Steel, 1)),
            "one plate, two reports");
        require(world.setBlockToAir(x, y, z - 1), "remove fixture controller");
        if (far != null)
            System.out.println("GTIE PASS: E1e both ends, split packets, restored mixed line and opposed sources");
        else System.out
            .println("GTIE PASS: E1d 112 EU, 13 short ticks, restored 320 EU, paid Bender and disabled MK I");
        return true;
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE E1d " + reason);
    }
}
