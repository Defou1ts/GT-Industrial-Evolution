package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;

import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;
import io.netty.buffer.Unpooled;

/** The control pair receives the same inputs directly. All four machines use native GT processing. */
final class FabricationSmoke {

    private static final int CHARGE = 32768;
    private final WorldServer world;
    private final Pos pos;
    private final ToolSmoke.Tester player;
    private final TileEntityChest chest;
    private final MTEBasicMachine[] stations = new MTEBasicMachine[4];
    private final int[] completed = new int[4];
    private int ticks;
    private boolean overlap;
    private FabricationPlan original;

    static ItemStack input(int i) {
        return i == 0 ? GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Steel, 2)
            : GTOreDictUnificator.get(OrePrefixes.wireGt01, Materials.Copper, 2);
    }

    static ItemStack output(int i) {
        return i == 0 ? GTOreDictUnificator.get(OrePrefixes.plate, Materials.Steel, 2)
            : GTOreDictUnificator.get(OrePrefixes.wireFine, Materials.Copper, 8);
    }

    static MTEBasicMachine install(WorldServer world, EntityPlayerMP player, int x, int y, int z, int index) {
        ItemStack item = (index == 0 ? ItemList.Machine_HV_Bender : ItemList.Machine_HV_Wiremill).get(1);
        require(
            world.isAirBlock(x, y, z)
                && ((ItemBlock) item.getItem()).placeBlockAt(item, player, world, x, y, z, 1, .5f, .5f, .5f, 0),
            "native HV");
        BaseMetaTileEntity host = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        MTEBasicMachine machine = (MTEBasicMachine) host.getMetaTileEntity();
        require(machine.setMainFacing(NORTH), "face");
        host.setFrontFacing(index == 0 ? EAST : WEST);
        host.setInventorySlotContents(machine.getCircuitSlot(), GTUtility.getIntegratedCircuit(1));
        return machine;
    }

    FabricationSmoke(WorldServer world, int x, int y, int z) {
        this.world = world;
        x = (x & ~15) + 7;
        z = (z & ~15) + 7;
        pos = new Pos(world.provider.dimensionId, x, y, z);
        player = new ToolSmoke.Tester(world, "M1");
        player.setPosition(x + .5, y + 1, z + 1.5);
        require(world.isAirBlock(x, y, z) && world.setBlock(x, y, z, Blocks.chest), "buffer");
        chest = (TileEntityChest) world.getTileEntity(x, y, z);
        for (int i = 0; i < 2; i++) {
            int a = x + 2 * i - 1;
            stations[i] = install(world, player, a, y, z, i);
            stations[i + 2] = install(world, player, a, y, z + 3, i);
            chest.setInventorySlotContents(i, input(i));
        }
    }

    private FabricationPair pair() {
        FabricationPair pair = FabricationPair.bind(player, pos, chest);
        require(pair != null && pair.valid(player), "local pair");
        return pair;
    }

    private void start() {
        FabricationPair cell = pair();
        original = cell.preview();
        require(original != null && original.inputs() == 4 && original.returns() == 0, "loaded maps");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            original.write(buf);
            require(original.same(FabricationPlan.read(buf, player.dimension)), "wire round trip");
            buf.clear();
            original.write(buf);
            buf.writeByte(1);
            require(FabricationPlan.read(buf, player.dimension) == null, "trailing bytes");
            require(
                !FabricationUI.INSTANCE.canInteractWith(player, FabricationUI.INSTANCE.readGuiData(player, buf)),
                "forged");
        } finally {
            buf.release();
        }
        ToolSmoke.Tester stranger = new ToolSmoke.Tester(world, "Other");
        stranger.setPosition(player.posX, player.posY, player.posZ);
        require(
            FabricationPair.bind(stranger, pos, chest)
                .preview() == null,
            "owner");
        FabricationPair denied = pair();
        player.capabilities.allowEdit = false;
        require(!denied.confirm(original), "revoked");
        player.capabilities.allowEdit = true;
        FabricationPair changed = pair();
        chest.setInventorySlotContents(1, null);
        require(!changed.confirm(original), "changed second slot");
        chest.setInventorySlotContents(1, input(1));
        FabricationPair blocked = pair();
        chest.setInventorySlotContents(3, GTUtility.copyAmount(64, output(1)));
        require(!blocked.confirm(original) && chest.getStackInSlot(3).stackSize == 64, "full return");
        chest.setInventorySlotContents(3, null);
        FabricationPair tool = pair();
        stations[0].setInventorySlotContents(stations[0].getCircuitSlot(), GTUtility.getIntegratedCircuit(2));
        require(!tool.confirm(original), "selector changed");
        stations[0].setInventorySlotContents(stations[0].getCircuitSlot(), GTUtility.getIntegratedCircuit(1));
        for (int i = 0; i < 2; i++) {
            require(
                ItemStack.areItemStacksEqual(chest.getStackInSlot(i), input(i))
                    && stations[i].getStackInSlot(stations[i].getInputSlot()) == null,
                "no debit");
            require(ItemStack.areItemStacksEqual(original.lanes[i].forecast, output(i)), "exact preview");
        }
        require(cell.confirm(original) && !cell.confirm(original), "load once");
        for (int i = 0; i < 2; i++) {
            require(
                chest.getStackInSlot(i) == null && chest.getStackInSlot(i + 2) == null
                    && ItemStack.areItemStacksEqual(stations[i].getStackInSlot(stations[i].getInputSlot()), input(i)),
                "physical transfer");
            MTEBasicMachine control = stations[i + 2];
            control.getBaseMetaTileEntity()
                .setInventorySlotContents(control.getInputSlot(), input(i));
        }
        for (MTEBasicMachine m : stations)
            require(((BaseMetaTileEntity) m.getBaseMetaTileEntity()).setStoredEU(CHARGE), "charge");
    }

    boolean tick() {
        if (++ticks < 30) return false;
        if (ticks == 30) {
            start();
            return false;
        }
        if (stations[0].mMaxProgresstime > 0 && stations[1].mMaxProgresstime > 0) overlap = true;
        boolean done = true;
        for (int i = 0; i < 4; i++) {
            MTEBasicMachine m = stations[i];
            if (m.mMaxProgresstime != 0 || m.getStackInSlot(m.getInputSlot()) != null
                || !ItemStack.areItemStacksEqual(m.getStackInSlot(m.getOutputSlot()), output(i % 2))) done = false;
            else if (completed[i] == 0) completed[i] = ticks - 30;
        }
        if (!done) return false;
        require(overlap, "parallel lanes");
        long[] eu = new long[2];
        for (int i = 0; i < 2; i++) {
            eu[i] = CHARGE - stations[i].getBaseMetaTileEntity()
                .getStoredEU();
            require(
                eu[i] > 0 && eu[i] == CHARGE - stations[i + 2].getBaseMetaTileEntity()
                    .getStoredEU() && completed[i] == completed[i + 2],
                "cost and time parity");
            require(
                BendingRecipe.selector(stations[i]) == 1
                    && eu[i] == 2L * original.lanes[i].rate * original.lanes[i].ticks,
                "normal cost");
        }
        FabricationPair stale = pair();
        FabricationPlan pickup = stale.preview();
        require(pickup != null && pickup.returns() == 10 && pickup.inputs() == 0, "ready");
        chest.setInventorySlotContents(3, input(1));
        require(
            !stale.confirm(pickup)
                && ItemStack.areItemStacksEqual(stations[0].getStackInSlot(stations[0].getOutputSlot()), output(0)),
            "blocked second return");
        chest.setInventorySlotContents(3, null);
        for (int i = 0; i < 2; i++) chest.setInventorySlotContents(i, input(i));
        FabricationPair again = pair();
        FabricationPlan turn = again.preview();
        require(
            turn != null && turn.inputs() == 4 && turn.returns() == 10 && again.confirm(turn) && !again.confirm(turn),
            "swap once");
        for (int i = 0; i < 2; i++) {
            require(
                ItemStack.areItemStacksEqual(chest.getStackInSlot(i + 2), output(i)) && chest.getStackInSlot(i) == null
                    && stations[i].getStackInSlot(stations[i].getOutputSlot()) == null
                    && ItemStack.areItemStacksEqual(stations[i].getStackInSlot(stations[i].getInputSlot()), input(i)),
                "conserved repeat");
        }
        System.out.println(
            "GTIE PASS: M1a HV 2 steel plates and 8 fine copper wire, concurrent, direct parity, full, denied, stale and replay, repeat 10/4, EU "
                + eu[0]
                + "+"
                + eu[1]
                + " ticks "
                + completed[0]
                + "+"
                + completed[1]);
        return true;
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE M1a " + reason);
    }
}
