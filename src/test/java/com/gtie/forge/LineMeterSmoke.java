package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import net.minecraft.init.Blocks;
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
import gregtech.api.metatileentity.implementations.MTEBasicGenerator;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTECable;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;

/** Compare the player-facing report against fuel, paid progress and independent reservoir deltas. */
final class LineMeterSmoke {

    private final WorldServer world;
    private final ToolSmoke.Tester player;
    private final int x, y, z;
    private final BaseMetaTileEntity battery;
    private final MTEBasicGenerator steam;
    private final MTEBasicMachine bend, wire;
    private final MTECable cable;
    private int ticks;
    private long initial, cell, cost, recipeEU;

    LineMeterSmoke(WorldServer world, int x, int y, int z) {
        this.world = world;
        this.x = (x & ~15) + 7;
        this.y = y;
        this.z = (z & ~15) + 7;
        player = new ToolSmoke.Tester(world, "LineMeter");
        player.setPosition(this.x + .5, y + 1, this.z + .5);
        player.setSneaking(true);
        BaseMetaTileEntity turbine = machine(ItemList.Generator_Steam_Turbine_MV, WEST);
        turbine.setFrontFacing(EAST);
        steam = (MTEBasicGenerator) turbine.getMetaTileEntity();
        battery = machine(ItemList.Battery_Buffer_1by1_MV, EAST);
        battery.setFrontFacing(WEST);
        battery.setInventorySlotContents(0, ItemList.Battery_RE_MV_Lithium.get(1));
        bend = (MTEBasicMachine) machine(ItemList.Machine_MV_Bender, NORTH).getMetaTileEntity();
        wire = (MTEBasicMachine) machine(ItemList.Machine_MV_Wiremill, SOUTH).getMetaTileEntity();
        require(bend.setMainFacing(NORTH) && wire.setMainFacing(SOUTH), "load faces");
        BaseMetaPipeEntity pipe = (BaseMetaPipeEntity) place(
            GTOreDictUnificator.get(OrePrefixes.cableGt04, Materials.Copper, 1),
            this.x,
            this.z);
        cable = (MTECable) pipe.getMetaTileEntity();
        for (ForgeDirection side : new ForgeDirection[] { NORTH, SOUTH, WEST, EAST })
            require(cable.connect(side) == 1, "connect " + side);
    }

    private BaseMetaTileEntity machine(ItemList item, ForgeDirection side) {
        return (BaseMetaTileEntity) place(item.get(1), x + side.offsetX, z + side.offsetZ);
    }

    private TileEntity place(ItemStack stack, int px, int pz) {
        require(
            world.blockExists(px, y, pz) && world.isAirBlock(px, y, pz)
                && ((ItemBlock) stack.getItem()).placeBlockAt(stack, player, world, px, y, pz, 1, .5F, .5F, .5F, 0),
            "placement");
        return world.getTileEntity(px, y, pz);
    }

    private static void start(MTEBasicMachine machine, ItemStack input) {
        require(((BaseMetaTileEntity) machine.getBaseMetaTileEntity()).setStoredEU(4096), "fixture charge");
        machine.getBaseMetaTileEntity()
            .setInventorySlotContents(machine.getCircuitSlot(), GTUtility.getIntegratedCircuit(1));
        machine.getBaseMetaTileEntity()
            .setInventorySlotContents(machine.getInputSlot(), input);
    }

    private long tanks() {
        return steam.getEUVar() + bend.getEUVar() + wire.getEUVar();
    }

    private void click() {
        require(
            player.theItemInWorldManager
                .activateBlockOrUseItem(player, world, player.getHeldItem(), x, y, z, 1, .5F, 1, .5F)
                && "gtie.meter.start".equals(player.lastMessage()),
            "meter click " + player.lastMessage());
    }

    boolean tick() {
        ++ticks;
        if (ticks == 40) {
            require(battery.setStoredEU(5200), "buffer charge");
            start(bend, GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Steel, 1));
            start(wire, GTOreDictUnificator.get(OrePrefixes.wireGt01, Materials.Copper, 1));
        }
        if (ticks == 42) click();
        if (ticks == 43) {
            initial = tanks();
            cell = battery.getStoredEU();
            require(
                bend.mProgresstime > 0 && wire.mProgresstime > 0,
                "both working " + bend.mProgresstime + "/" + wire.mProgresstime);
            steam.mFluid = GTModHandler.getSteam(4800);
        }
        if (ticks > 43 && ticks <= 63) recipeEU += cost;
        cost = bend.mEUt + wire.mEUt;
        if (ticks == 63) {
            long output = cell - battery.getStoredEU();
            long reserve = initial - tanks();
            long loss = 1800 + output + reserve - recipeEU;
            require("gtie.meter.deficit".equals(player.lastMessage()), "report " + player.lastMessage());
            require(steam.mFluid == null || steam.mFluid.amount == 0, "steam consumed");
            require(
                output > 0 && output % 130 == 0 && loss > 0 && loss * 130 == (output + 1800 - steam.getEUVar()) * 4,
                "packet balance");
            require(
                recipeEU > 1800 && player.matchesMeter(1800, recipeEU, recipeEU + loss - 1800, output, reserve, loss),
                "measured totals");
            System.out.println(
                "GTIE E1: 4800 L -> 1800 EU, recipes " + recipeEU
                    + ", buffer "
                    + output
                    + ", reserve "
                    + reserve
                    + ", loss "
                    + loss
                    + ", deficit "
                    + (recipeEU + loss - 1800));
        }
        if (ticks == 64) click();
        if (ticks == 67) cable.disconnect(NORTH);
        if (ticks == 68) {
            require("gtie.meter.unknown".equals(player.lastMessage()), "lost branch");
            require(cable.connect(NORTH) == 1, "reconnect");
        }
        if (ticks == 70) click();
        if (ticks == 73) player.capabilities.allowEdit = false;
        if (ticks == 74) {
            require("gtie.meter.unknown".equals(player.lastMessage()), "revoked edits");
            player.capabilities.allowEdit = true;
        }
        if (ticks == 76) click();
        if (ticks == 79) require(world.setBlock(x, y - 1, z, Blocks.cobblestone), "fill open end");
        if (ticks == 80) require("gtie.meter.unknown".equals(player.lastMessage()), "changed open end");
        if (ticks < 150) return false;
        require(
            ItemStack.areItemStacksEqual(
                bend.getStackInSlot(bend.getOutputSlot()),
                GTOreDictUnificator.get(OrePrefixes.plate, Materials.Steel, 1))
                && ItemStack.areItemStacksEqual(
                    wire.getStackInSlot(wire.getOutputSlot()),
                    GTOreDictUnificator.get(OrePrefixes.wireFine, Materials.Copper, 4)),
            "both outputs");
        require(player.meterReports == 1 && player.getHeldItem().stackSize == 1, "one report");
        System.out
            .println("GTIE PASS: E1 MV steam, battery, bender, wiremill, 20 ticks, broken link and revoked access");
        return true;
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError("GTIE E1 " + reason);
    }
}
