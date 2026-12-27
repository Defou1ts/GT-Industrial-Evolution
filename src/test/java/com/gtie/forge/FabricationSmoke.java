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
    private boolean overlap, compared;
    private final boolean[] profiled = new boolean[2];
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

    private void profile(int index) {
        MTEBasicMachine machine = stations[index];
        BaseMetaTileEntity host = (BaseMetaTileEntity) machine.getBaseMetaTileEntity();
        if (profiled[index] || !host.isActive() || machine.mProgresstime <= 0) return;
        long eu = host.getStoredEU();
        int progress = machine.mProgresstime;
        Pos cell = new Pos(player.dimension, host.xCoord, host.yCoord, host.zCoord);
        Survey page = Survey.begin(cell, cell)
            .sample(p -> Survey.sample(player, p), 1);
        SurveyUI.Selection source = new SurveyUI.Selection(player);
        source.first = source.last = cell;
        SurveyUI.Display display = new SurveyUI.Display(player, page, source);
        ProcessProfile sample = ProcessProfile.inspect(player, display, 0, 0, 0);
        require(sample.status == ProcessProfile.Status.READY, "AR-11 host " + index + " " + sample.status);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            sample.write(buf);
            ProcessProfile copy = ProcessProfile.read(buf);
            require(
                copy != null && copy.wire == (index == 1)
                    && copy.now.feed == output(index).stackSize
                    && copy.now.units() == output(index).stackSize
                    && copy.selector == 1
                    && copy.voltage == 512
                    && copy.ticks == original.lanes[index].ticks
                    && copy.eut == original.lanes[index].rate
                    && ItemStack.areItemStacksEqual(copy.input, GTUtility.copyAmount(1, input(index)))
                    && ItemStack
                        .areItemStacksEqual(copy.output, GTUtility.copyAmount(index == 0 ? 1 : 4, output(index))),
                "AR-11 registered operation");
            CycleTrace replay = new CycleTrace(copy.now, null);
            CycleTrace.Frame end = replay.at(replay.last());
            require(
                copy.now.progress == progress && copy.now.stored == eu
                    && end.tick == 1200
                    && end.total() == output(index).stackSize
                    && end.a.paid == (copy.ticks * (end.total() / copy.output.stackSize) - progress) * copy.eut,
                "AR-22 productive ticks " + index);
            System.out.println(
                "GTIE PASS: AR-22 HV " + index
                    + " made "
                    + end.total()
                    + " predicted EU "
                    + end.a.paid
                    + " from progress "
                    + progress);
        } finally {
            buf.release();
        }
        ToolSmoke.Tester visitor = new ToolSmoke.Tester(world, "AR11visitor");
        visitor.setPosition(player.posX, player.posY, player.posZ);
        require(
            ProcessProfile.inspect(visitor, display, 0, 0, 0).status == ProcessProfile.Status.RESCAN,
            "foreign window");
        SurveyUI.Selection theirs = new SurveyUI.Selection(visitor);
        theirs.first = theirs.last = cell;
        require(
            ProcessProfile.inspect(visitor, new SurveyUI.Display(visitor, page, theirs), 0, 0, 0).status
                == ProcessProfile.Status.RESCAN,
            "foreign machine");
        require(
            ProcessProfile.inspect(player, display, 1, 0, 0).status == ProcessProfile.Status.RESCAN,
            "outside survey");
        player.capabilities.allowEdit = false;
        require(
            ProcessProfile.inspect(player, display, 0, 0, 0).status == ProcessProfile.Status.RESCAN,
            "revoked access");
        player.capabilities.allowEdit = true;
        require(eu == host.getStoredEU() && progress == machine.mProgresstime, "profile changed operation");
        profiled[index] = true;
        System.out.println(
            "GTIE PASS: AR-11 HV " + index
                + " output "
                + sample.output.stackSize
                + " at "
                + sample.eut
                + " EU/t for "
                + sample.ticks
                + " ticks, bounds, visitor, revoked");
    }

    private void compare() {
        if (compared) return;
        for (MTEBasicMachine station : stations) if (!station.getBaseMetaTileEntity()
            .isActive() || station.mProgresstime <= 0) return;
        SurveyUI.Selection source = new SurveyUI.Selection(player);
        source.first = new Pos(pos.dimension, pos.x - 1, pos.y, pos.z);
        source.last = new Pos(pos.dimension, pos.x + 1, pos.y, pos.z + 3);
        Survey page = Survey.begin(source.first, source.last)
            .sample(p -> Survey.sample(player, p), 12);
        SurveyUI.Display display = new SurveyUI.Display(player, page, source);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int i = 0; i < 2; i++) {
                int x = 2 * i;
                ProcessProfile pair = ProcessProfile.inspectPair(player, display, x, 0, 0, x, 0, 3);
                require(pair.status == ProcessProfile.Status.READY, "AR-12 pair " + pair.status);
                buf.clear();
                pair.write(buf);
                require(ProcessProfile.read(buf) == null, "pair as single");
                buf.readerIndex(0);
                ProcessProfile decoded = ProcessProfile.read(buf, true);
                int n = output(i).stackSize;
                require(decoded != null && decoded.now.units() == n && decoded.second.units() == n, "local pair");
                CycleTrace joint = new CycleTrace(decoded.now, decoded.second);
                require(
                    joint.at(0)
                        .total() == 0
                        && joint.at(joint.last())
                            .total() == 2 * n,
                    "AR-22 independent pair");
                buf.readerIndex(0);
                buf.setInt(buf.writerIndex() - 4, -1);
                require(ProcessProfile.read(buf, true) == null, "bad second limit");
            }
        } finally {
            buf.release();
        }
        require(
            ProcessProfile.inspectPair(player, display, 0, 0, 0, 0, 0, 0).status == ProcessProfile.Status.RESCAN,
            "duplicate machine");
        require(
            ProcessProfile.inspectPair(player, display, 0, 0, 0, 0, 0, 4).status == ProcessProfile.Status.RESCAN,
            "unseen partner");
        require(
            ProcessProfile.inspectPair(player, display, 0, 0, 0, 2, 0, 3).status == ProcessProfile.Status.MISMATCH,
            "unrelated product");
        ItemStack feed = stations[2].getStackInSlot(stations[2].getInputSlot());
        require(!feed.hasTagCompound(), "plain feed");
        feed.setTagCompound(new net.minecraft.nbt.NBTTagCompound());
        try {
            require(
                ProcessProfile.inspectPair(player, display, 0, 0, 0, 0, 0, 3).status == ProcessProfile.Status.RECIPE,
                "tagged partner feed");
        } finally {
            feed.setTagCompound(null);
        }
        player.capabilities.allowEdit = false;
        require(
            ProcessProfile.inspectPair(player, display, 0, 0, 0, 0, 0, 3).status == ProcessProfile.Status.RESCAN,
            "pair revoked");
        player.capabilities.allowEdit = true;
        compared = true;
        System.out.println("GTIE PASS: AR-12 HV 2+2 plates, 8+8 wires, duplicate, bounds, mismatch, NBT, revoked");
    }

    boolean tick() {
        if (++ticks < 30) return false;
        if (ticks == 30) {
            start();
            return false;
        }
        if (stations[0].mMaxProgresstime > 0 && stations[1].mMaxProgresstime > 0) overlap = true;
        profile(0);
        profile(1);
        compare();
        boolean done = true;
        for (int i = 0; i < 4; i++) {
            MTEBasicMachine m = stations[i];
            if (m.mMaxProgresstime != 0 || m.getStackInSlot(m.getInputSlot()) != null
                || !ItemStack.areItemStacksEqual(m.getStackInSlot(m.getOutputSlot()), output(i % 2))) done = false;
            else if (completed[i] == 0) completed[i] = ticks - 30;
        }
        if (!done) return false;
        require(overlap && compared && profiled[0] && profiled[1], "parallel paid lanes");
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
