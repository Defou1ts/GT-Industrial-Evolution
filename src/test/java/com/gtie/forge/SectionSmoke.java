package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.UP;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;

import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTUtility;
import io.netty.buffer.Unpooled;

/** Physical comparison. Hopper → machines → HV chest buffers → collectors. Only the square has a shared inlet. */
final class SectionSmoke {

    private static final int CHARGE = 32768;
    private final WorldServer world;
    private final Pos pos;
    private final ToolSmoke.Tester player;
    private final TileEntityChest inlet;
    private final BaseMetaTileEntity outlet;
    private final MTEBasicMachine[] machines = new MTEBasicMachine[4];
    private final IInventory[] collectors = new IInventory[3];
    private int ticks;
    private boolean overlap;
    private int exactStart;
    private final SingleMachineSmoke single;
    private final BufferRouteSmoke route, paired;
    private final SplitRouteSmoke fork;
    private final AssignedRouteSmoke assigned;
    private final GatherRouteSmoke gathered;
    private final MTEBasicMachine[] split = new MTEBasicMachine[2];
    private final TileEntityChest sharedIn, sharedOut;
    private final ToolSmoke.Tester splitOwner;
    private final Pos sharedPos;

    static BaseMetaTileEntity buffer(WorldServer world, EntityPlayerMP player, int x, int y, int z) {
        ItemStack item = ItemList.Automation_ChestBuffer_HV.get(1);
        require(
            world.isAirBlock(x, y, z)
                && ((ItemBlock) item.getItem()).placeBlockAt(item, player, world, x, y, z, 1, .5f, .5f, .5f, 0),
            "HV buffer");
        BaseMetaTileEntity tile = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        tile.setFrontFacing(UP);
        return tile;
    }

    static IInventory place(WorldServer world, int x, int y, int z, boolean hopper) {
        require(
            world.isAirBlock(x, y, z) && world.setBlock(x, y, z, hopper ? Blocks.hopper : Blocks.chest, 0, 3),
            "port");
        return (IInventory) world.getTileEntity(x, y, z);
    }

    static void supply(IInventory hopper) {
        // Wire arrives first. The ordinary straight pair would send it to the bender.
        hopper.setInventorySlotContents(0, FabricationSmoke.input(1));
        hopper.setInventorySlotContents(1, FabricationSmoke.input(0));
        hopper.markDirty();
    }

    static BaseMetaTileEntity install(WorldServer world, EntityPlayerMP owner, int x, int y, int z,
        MTEBasicMachine[] machines) {
        BaseMetaTileEntity out = emptySquare(world, owner, x, y, z, machines, true);
        supply((IInventory) world.getTileEntity(x, y + 1, z));
        return out;
    }

    static BaseMetaTileEntity emptySquare(WorldServer world, EntityPlayerMP owner, int x, int y, int z,
        MTEBasicMachine[] machines, boolean collector) {
        place(world, x, y, z, false);
        machines[0] = FabricationSmoke.install(world, owner, x - 1, y, z, 0);
        machines[1] = FabricationSmoke.install(world, owner, x, y, z + 1, 1);
        require(machines[1].setMainFacing(EAST), "wiremill face");
        machines[0].getBaseMetaTileEntity()
            .setFrontFacing(SOUTH);
        machines[0].mItemTransfer = machines[1].mItemTransfer = true;
        BaseMetaTileEntity out = buffer(world, owner, x - 1, y, z + 1);
        if (collector) place(world, x - 1, y - 1, z + 1, false);
        place(world, x, y + 1, z, true);
        return out;
    }

    SectionSmoke(WorldServer world, int x, int y, int z) {
        this.world = world;
        x = (x & ~15) + 7;
        z = (z & ~15) + 7;
        pos = new Pos(world.provider.dimensionId, x, y, z);
        route = new BufferRouteSmoke(world, x, y + 18, z, false);
        paired = new BufferRouteSmoke(world, x, y + 24, z, true);
        fork = new SplitRouteSmoke(world, x, y + 30, z);
        assigned = new AssignedRouteSmoke(world, x, y + 36, z);
        gathered = new GatherRouteSmoke(world, x, y + 41, z);
        single = new SingleMachineSmoke(world, x, y + 12, z);
        player = new ToolSmoke.Tester(world, "M1b");
        player.setPosition(x + .5, y, z - 1.5);
        outlet = install(world, player, x, y, z, machines);
        sharedPos = new Pos(world.provider.dimensionId, x, y + 6, z);
        splitOwner = new ToolSmoke.Tester(world, "M1d");
        splitOwner.setPosition(x + .5, y + 6, z - 1.5);
        install(world, splitOwner, x, y + 6, z, split);
        IInventory mixed = (IInventory) world.getTileEntity(x, y + 7, z);
        for (int i = 0; i < 2; i++)
            mixed.setInventorySlotContents(i, GTUtility.copyAmount(5, FabricationSmoke.input(0)));
        sharedIn = (TileEntityChest) world.getTileEntity(x, y + 6, z);
        sharedOut = (TileEntityChest) world.getTileEntity(x - 1, y + 5, z + 1);
        inlet = (TileEntityChest) world.getTileEntity(x, y, z);
        collectors[0] = (IInventory) world.getTileEntity(x - 1, y - 1, z + 1);
        for (int i = 0; i < 2; i++) {
            int a = x + 6 * i - 3;
            machines[i + 2] = FabricationSmoke.install(world, player, a, y, z + 4, i);
            machines[i + 2].mItemTransfer = true;
            buffer(world, player, a + 1 - 2 * i, y, z + 4);
            collectors[i + 1] = place(world, a + 1 - 2 * i, y - 1, z + 4, false);
            place(world, a, y + 1, z + 4, true).setInventorySlotContents(0, FabricationSmoke.input(i));
        }
    }

    private FabricationPair pair() {
        FabricationPair pair = FabricationPair.bind(player, pos, inlet);
        require(pair != null && pair.section() && pair.valid(player), "binding");
        return pair;
    }

    private void start() {
        FabricationPair offer = pair();
        FabricationPlan first = offer.preview();
        require(first != null, "no route through empty outlet");
        require(first.alternate != null && first.slot(0) == 0, "two legal recipe assignments");
        require(first.lanes[0].forecast.stackSize == 4 && first.lanes[1].forecast.stackSize == 4, "alternate products");
        FabricationPlan plan = first.alternate;
        require(
            plan != null && plan.section() && plan.inputs() == 4 && plan.slot(0) == 1 && plan.slot(1) == 0,
            "hopper route");
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            first.write(packet);
            int length = packet.writerIndex();
            FabricationPlan received = FabricationPlan.read(packet, player.dimension);
            require(first.same(received) && plan.same(received.alternate), "both assignments roundtrip");
            packet.setIndex(0, length - 4);
            require(FabricationPlan.read(packet, player.dimension) == null, "missing route");
            packet.setIndex(0, length);
            packet.setByte(length - 2, plan.slot(0));
            require(FabricationPlan.read(packet, player.dimension) == null, "one source twice");
        } finally {
            packet.release();
        }
        PresetSmoke.saveAlternate(player, first, inlet);
        FabricationPair denied = pair();
        outlet.setOwnerUuid(UUID.randomUUID());
        require(!denied.confirm(plan), "revoked outlet");
        outlet.setOwnerUuid(player.getUniqueID());
        FabricationPair stale = pair();
        machines[1].mItemTransfer = false;
        require(!stale.confirm(plan), "auto output changed");
        machines[1].mItemTransfer = true;
        FabricationPair full = pair();
        for (int i = 0; i < 26; i++) outlet.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
        require(!full.confirm(plan), "cannot share last slot");
        for (int i = 0; i < 26; i++) outlet.setInventorySlotContents(i, null);
        FabricationPair changed = pair();
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(20, FabricationSmoke.input(1)));
        FabricationPlan partial = pair().preview().alternate;
        require(
            partial != null && partial.lanes[1].feed.stackSize == 16 && partial.remaining(1, true).stackSize == 4,
            "bounded lot");
        require(!changed.confirm(plan), "stale wire");
        inlet.setInventorySlotContents(0, FabricationSmoke.input(1));
        for (int i = 0; i < 2; i++) {
            require(
                ItemStack.areItemStacksEqual(inlet.getStackInSlot(1 - i), FabricationSmoke.input(i))
                    && machines[i].getStackInSlot(machines[i].getInputSlot()) == null,
                "no debit");
            require(ItemStack.areItemStacksEqual(plan.lanes[i].forecast, FabricationSmoke.output(i)), "forecast");
            require(
                ItemStack.areItemStacksEqual(
                    machines[i + 2].getStackInSlot(machines[i + 2].getInputSlot()),
                    FabricationSmoke.input(i)),
                "reference hopper");
        }
        require(offer.confirm(plan) && !offer.confirm(plan), "one approval");
        for (MTEBasicMachine m : machines)
            require(((BaseMetaTileEntity) m.getBaseMetaTileEntity()).setStoredEU(CHARGE), "charge");
    }

    static int count(IInventory chest, ItemStack type) {
        int count = 0;
        for (int i = 0; i < chest.getSizeInventory(); i++) {
            ItemStack stack = chest.getStackInSlot(i);
            if (stack != null && (type == null || type.isItemEqual(stack))) count += stack.stackSize;
        }
        return count;
    }

    boolean tick() {
        if (++ticks < 60) return false;
        route.tick(ticks);
        paired.tick(ticks);
        fork.tick(ticks);
        assigned.tick(ticks);
        gathered.tick(ticks);
        if (ticks == 120) startShared();
        if (ticks == 130) single.start();
        if (ticks > 130) single.tick();
        if (exactStart > 0) return verifyExact();
        if (ticks == 60) {
            start();
            return false;
        }
        if (machines[0].mMaxProgresstime > 0 && machines[1].mMaxProgresstime > 0) overlap = true;
        if (count(collectors[0], null) < 10 || count(collectors[1], null) + count(collectors[2], null) < 10)
            return false;
        require(
            overlap && count(inlet, null) == 0 && count(outlet, null) == 0 && count(collectors[0], null) == 10,
            "conservation");
        long[] eu = new long[2];
        for (int i = 0; i < 2; i++) {
            ItemStack expected = FabricationSmoke.output(i);
            require(
                count(collectors[0], expected) == expected.stackSize
                    && count(collectors[i + 1], expected) == expected.stackSize
                    && count(collectors[i + 1], null) == expected.stackSize,
                "collector parity");
            eu[i] = CHARGE - machines[i].getBaseMetaTileEntity()
                .getStoredEU();
            require(
                eu[i] > 0 && eu[i] == CHARGE - machines[i + 2].getBaseMetaTileEntity()
                    .getStoredEU(),
                "energy parity");
        }
        for (MTEBasicMachine machine : machines) require(
            machine.getStackInSlot(machine.getInputSlot()) == null
                && machine.getStackInSlot(machine.getOutputSlot()) == null
                && machine.mMaxProgresstime == 0,
            "empty machines");
        System.out.println(
            "GTIE PASS: M1b one mixed hopper and collector vs two each, 2 plates and 8 fine wire, revoked, stale, full, replay, EU "
                + eu[0]
                + "+"
                + eu[1]
                + " collector ticks "
                + (ticks - 60));
        startExact();
        return false;
    }

    private FabricationPair shared() {
        return FabricationPair.bind(splitOwner, sharedPos, sharedIn);
    }

    private void startShared() {
        require(sharedIn.getStackInSlot(0).stackSize == 10 && count(sharedIn, null) == 10, "hopper merged steel");
        FabricationPair pair = shared();
        FabricationPlan plan = pair.preview();
        require(
            plan != null && plan.shared() && plan.alternate == null && plan.maximum(1, 3) == 7,
            "one physical source");
        require(
            plan.select(8, 3) == null && plan.select(2, 9) == null
                && plan.select(4, 6)
                    .remaining(0, true) == null,
            "combined cap");
        FabricationPlan chosen;
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            plan.write(buf);
            FabricationPlan page = FabricationPlan.read(buf, splitOwner.dimension);
            require(plan.same(page), "shared page");
            buf.clear();
            buf.writeLong(7)
                .writeByte(6)
                .writeByte(5);
            require(plan.request(1, 7, buf) == null, "overdraw packet");
            buf.clear();
            buf.writeLong(7)
                .writeByte(3)
                .writeByte(2);
            chosen = plan.request(1, 7, buf);
            require(
                chosen.same(page.select(3, 2)) && chosen.remaining(0, true).stackSize == 5
                    && chosen.remaining(1, true).stackSize == 5,
                "shared preview");
        } finally {
            buf.release();
        }
        require(
            chosen.same(plan.select(plan.lanes[0].cyclesFor(3), plan.lanes[1].cyclesFor(3)))
                && plan.select(plan.lanes[0].cyclesFor(9), plan.lanes[1].cyclesFor(3)) == null,
            "rounding on a shared stock cannot spend the last ingot twice");
        require(shared().submit(chosen, true) && count(sharedIn, null) == 10, "save shared without debit");
        FabricationPreset preset = pair.preset(plan);
        require(preset.route(plan) == plan && chosen.same(plan.select(preset.bend, preset.wire)), "shared preset");
        FabricationPair stale = shared();
        sharedIn.setInventorySlotContents(0, GTUtility.copyAmount(9, FabricationSmoke.input(0)));
        require(!stale.confirm(chosen) && count(sharedIn, null) == 9, "changed shared count");
        sharedIn.setInventorySlotContents(0, GTUtility.copyAmount(1, FabricationSmoke.input(0)));
        require(shared().preview() == null, "one ingot cannot feed both");
        sharedIn.setInventorySlotContents(0, GTUtility.copyAmount(10, FabricationSmoke.input(0)));
        require(!shared().confirm(plan) && count(sharedIn, null) == 10, "ceilings are not an order");
        require(pair.confirm(chosen) && !pair.confirm(chosen) && count(sharedIn, null) == 5, "one debit");
        for (int i = 0; i < 2; i++) {
            require(split[i].getStackInSlot(split[i].getInputSlot()).stackSize == (i == 0 ? 3 : 2), "split load");
            require(((BaseMetaTileEntity) split[i].getBaseMetaTileEntity()).setStoredEU(CHARGE), "split power");
        }
    }

    private void verifyShared() {
        ItemStack wire = gregtech.api.util.GTOreDictUnificator
            .get(gregtech.api.enums.OrePrefixes.wireGt01, gregtech.api.enums.Materials.Steel, 4);
        require(
            count(sharedIn, null) == 5 && count(sharedIn, FabricationSmoke.input(0)) == 5
                && count(sharedOut, FabricationSmoke.output(0)) == 3
                && count(sharedOut, wire) == 4
                && count(sharedOut, null) == 7,
            "split delivered once");
        for (int i = 0; i < 2; i++) require(
            split[i].mMaxProgresstime == 0 && split[i].getStackInSlot(split[i].getInputSlot()) == null
                && split[i].getStackInSlot(split[i].getOutputSlot()) == null
                && CHARGE - split[i].getBaseMetaTileEntity()
                    .getStoredEU() == (i == 0 ? 16128 : 3200),
            "split energy");
        System.out.println(
            "GTIE PASS: M1d 10 steel, 3 plates, 4 steel wires, 5 left, 16128+3200 EU, merged hopper, stale and overdraw rejected");
    }

    private void startExact() {
        exactStart = ticks;
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(9, FabricationSmoke.input(0)));
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(6, FabricationSmoke.input(1)));
        FabricationPair offer = pair();
        FabricationPlan plan = offer.preview();
        require(plan != null && plan.lanes[0].cycles == 9 && plan.lanes[1].cycles == 6, "bulk quote");
        FabricationPlan order;
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            plan.write(packet);
            FabricationPlan shown = FabricationPlan.read(packet, player.dimension);
            require(plan.same(shown), "bulk preview packet");
            packet.clear();
            packet.writeLong(42)
                .writeByte(3)
                .writeByte(2);
            order = plan.request(1, 42, packet);
            require(
                order != null && order.same(shown.select(3, 2))
                    && order.inputs() == 5
                    && order.lanes[0].forecast.stackSize == 3
                    && order.lanes[1].forecast.stackSize == 8,
                "two exact requests");
            for (int[] invalid : new int[][] { { 0, 2 }, { 3, 0 }, { 10, 2 }, { 3, 7 }, { 255, 255 } }) {
                packet.clear();
                packet.writeLong(42)
                    .writeByte(invalid[0])
                    .writeByte(invalid[1]);
                require(plan.request(1, 42, packet) == null, "invalid cycle count");
            }
            packet.clear();
            packet.writeLong(42);
            require(plan.request(1, 42, packet) == null, "absent counts");
            packet.writeByte(3)
                .writeByte(2);
            require(plan.request(2, 43, packet) == null, "wrong revision");
            packet.setIndex(0, 10);
            packet.writeByte(0);
            require(plan.request(1, 42, packet) == null, "trailing count");
        } finally {
            packet.release();
        }

        FabricationPlan rounded = plan.select(plan.lanes[0].cyclesFor(3), plan.lanes[1].cyclesFor(10));
        require(
            rounded != null && rounded.inputs() == 6
                && rounded.lanes[1].cycles == 3
                && rounded.lanes[1].forecast.stackSize == 12
                && rounded.remaining(1, true).stackSize == 3,
            "ten fine wires need three inputs");
        order = PresetSmoke.repeat(player, plan, inlet, order);
        FabricationPair changed = pair();
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(5, FabricationSmoke.input(1)));
        require(!changed.confirm(order), "changed spare even though requested amount still fits");
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(6, FabricationSmoke.input(1)));
        for (int i = 0; i < 25; i++) outlet.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
        outlet.setInventorySlotContents(25, GTUtility.copyAmount(61, FabricationSmoke.output(0)));
        outlet.setInventorySlotContents(26, GTUtility.copyAmount(56, FabricationSmoke.output(1)));
        FabricationPair tight = pair();
        FabricationPlan small = tight.preview();
        require(order.same(small), "only three plates and eight wires fit");
        require(
            small.lanes[1].cyclesFor(10) == 0 && !pair().confirm(rounded) && count(inlet, null) == 15,
            "an outlet with room for eight cannot silently shorten an order for ten");
        outlet.setInventorySlotContents(26, GTUtility.copyAmount(57, FabricationSmoke.output(1)));
        require(pair().preset(pair().preview()) == FabricationPreset.BLOCKED, "preset cannot shrink");
        require(!tight.confirm(small) && count(inlet, null) == 15, "lost room for one wire, reject whole order");
        for (int i = 0; i < 27; i++) outlet.setInventorySlotContents(i, null);
        FabricationPair revoked = pair();
        player.capabilities.allowEdit = false;
        require(!revoked.confirm(order) && count(inlet, null) == 15, "denied exact order");
        player.capabilities.allowEdit = true;
        require(
            order.same(plan.select(plan.lanes[0].cyclesFor(3), plan.lanes[1].cyclesFor(7))),
            "seven requested fine wires round to the checked two-cycle load");
        require(offer.confirm(order) && !offer.confirm(order), "exact transfer once");
        for (int i = 0; i < 2; i++) {
            require(
                machines[i].getStackInSlot(machines[i].getInputSlot()).stackSize == (i == 0 ? 3 : 2),
                "selected load");
            require(((BaseMetaTileEntity) machines[i].getBaseMetaTileEntity()).setStoredEU(CHARGE), "exact charge");
        }
    }

    private boolean verifyExact() {
        require(
            count(inlet, FabricationSmoke.input(0)) == 6 && count(inlet, FabricationSmoke.input(1)) == 4,
            "reserved stock untouched");
        if (ticks - exactStart < 240 || count(collectors[0], null) < 21) return false;
        require(
            count(collectors[0], FabricationSmoke.output(0)) == 5
                && count(collectors[0], FabricationSmoke.output(1)) == 16
                && count(collectors[0], null) == 21
                && count(outlet, null) == 0,
            "exact delivery");
        for (int i = 0; i < 2; i++) {
            require(
                CHARGE - machines[i].getBaseMetaTileEntity()
                    .getStoredEU() == (i == 0 ? 16128 : 12800)
                    && machines[i].getStackInSlot(machines[i].getInputSlot()) == null
                    && machines[i].getStackInSlot(machines[i].getOutputSlot()) == null
                    && machines[i].mMaxProgresstime == 0,
                "exact EU and no refill");
        }
        verifyShared();
        single.verify();
        route.verify();
        paired.verify();
        fork.verify();
        assigned.verify();
        gathered.verify();
        System.out.println("GTIE PASS: M1l 10 to 12, shared limit and outlet rejection, 7 to 8 delivered");
        System.out.println(
            "GTIE PASS: M1k stored, reversed, replaced and recalled 3+2, no save debit, denied, malformed, limited and replay");
        System.out.println(
            "GTIE PASS: M1c 3/2 cycles, 3 plates and 8 wires, 6/4 left, 16128+12800 EU, bounded outlet, denial, stale, invalid and replay");
        return true;
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE M1b " + reason);
    }
}
