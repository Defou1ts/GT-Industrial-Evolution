package com.gtie.forge;

import static com.gtie.forge.SectionSmoke.count;

import java.util.UUID;

import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.world.WorldServer;

import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTUtility;
import io.netty.buffer.Unpooled;

/** Direct HV orders share a physical supply but never submit work to the other machine. */
final class SingleMachineSmoke {

    private static final int CHARGE = 32768;
    private final MTEBasicMachine[] machines = new MTEBasicMachine[2];
    private final ToolSmoke.Tester owner;
    private final BaseMetaTileEntity outlet;
    private final IInventory inlet, collector;
    private boolean overlapping;

    SingleMachineSmoke(WorldServer world, int x, int y, int z) {
        owner = new ToolSmoke.Tester(world, "M1e");
        owner.setPosition(x + .5, y, z - 1.5);
        outlet = SectionSmoke.install(world, owner, x, y, z, machines);
        inlet = (IInventory) world.getTileEntity(x, y, z);
        collector = (IInventory) world.getTileEntity(x - 1, y - 1, z + 1);
        IInventory hopper = (IInventory) world.getTileEntity(x, y + 1, z);
        hopper.setInventorySlotContents(0, GTUtility.copyAmount(6, FabricationSmoke.input(0)));
        hopper.setInventorySlotContents(1, GTUtility.copyAmount(4, FabricationSmoke.input(1)));
        hopper.markDirty();
    }

    private BaseMetaTileEntity host(int lane) {
        return (BaseMetaTileEntity) machines[lane].getBaseMetaTileEntity();
    }

    private FabricationPair click(int lane) {
        BaseMetaTileEntity tile = host(lane);
        FabricationPair offer = FabricationPair
            .bind(owner, new Pos(owner.dimension, tile.xCoord, tile.yCoord, tile.zCoord), tile);
        require(offer != null && offer.section() && offer.single == lane, "clicked machine");
        return offer;
    }

    void start() {
        require(count(inlet, null) == 10, "hopper supplied");
        FabricationPair wire = click(1);
        FabricationPlan page = wire.preview();
        require(
            page != null && page.alternate != null && page.slot(1) == 0 && page.alternate.slot(1) == 1,
            "wire sources");
        FabricationPlan order = page.alternate.select(0, 2);
        require(order != null && order.inputs() == 2 && order.lanes[1].forecast.stackSize == 8, "copper only");
        require(page.alternate.select(1, 2) == null && page.alternate.select(0, 0) == null, "forged second machine");
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int length = packet.writerIndex();
            FabricationPlan decoded = FabricationPlan.read(packet, owner.dimension);
            require(page.same(decoded) && page.alternate.same(decoded.alternate), "direct choices roundtrip");
            packet.setIndex(0, length);
            packet.setByte(13, 2);
            require(FabricationPlan.read(packet, owner.dimension) == null, "invalid machine");
            packet.clear();
            packet.writeLong(17)
                .writeByte(2)
                .writeByte(1);
            require(page.request(2, 17, packet) == null, "pair payload rejected");
            packet.setIndex(0, 9);
            require(page.request(2, 18, packet) == null, "wrong window");
            packet.setIndex(0, 9);
            require(order.same(page.request(2, 17, packet)), "only one amount from client");
        } finally {
            packet.release();
        }
        require(!click(0).confirm(order), "wrong target");
        FabricationPair denied = click(1);
        host(0).setOwnerUuid(UUID.randomUUID());
        require(!denied.confirm(order), "other owner");
        host(0).setOwnerUuid(owner.getUniqueID());
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(3, FabricationSmoke.input(1)));
        require(!click(1).confirm(order), "changed input");
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(4, FabricationSmoke.input(1)));
        for (int i = 0; i < 26; i++) outlet.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
        outlet.setInventorySlotContents(26, GTUtility.copyAmount(56, FabricationSmoke.output(1)));
        FabricationPair tight = click(1);
        FabricationPlan quote = tight.preview();
        require(order.same(quote) && quote.alternate == null && quote.select(0, 3) == null, "one fitting slot");
        outlet.setInventorySlotContents(26, GTUtility.copyAmount(57, FabricationSmoke.output(1)));
        require(!tight.confirm(quote) && count(inlet, null) == 10, "lost capacity");
        outlet.setInventorySlotContents(26, GTUtility.copyAmount(56, FabricationSmoke.output(1)));
        require(wire.confirm(order) && !wire.confirm(order), "one direct approval");
        require(
            count(inlet, null) == 8 && machines[0].getStackInSlot(machines[0].getInputSlot()) == null
                && host(0).getStoredEU() == 0
                && click(1).preview() == null,
            "idle bender and busy wiremill");
        for (int i = 0; i < 27; i++) outlet.setInventorySlotContents(i, null);
        require(host(1).setStoredEU(CHARGE), "wire charge");
    }

    void tick() {
        if (overlapping || machines[1].mMaxProgresstime <= 0) return;
        int progress = machines[1].mProgresstime;
        long energy = host(1).getStoredEU();
        ItemStack remaining = ItemStack.copyItemStack(machines[1].getStackInSlot(machines[1].getInputSlot()));
        FabricationPair bend = click(0);
        FabricationPlan order = bend.preview()
            .select(3, 0);
        require(order != null && bend.confirm(order) && !bend.confirm(order), "bend during drawing");
        require(
            machines[1].mProgresstime == progress && host(1).getStoredEU() == energy
                && ItemStack.areItemStacksEqual(remaining, machines[1].getStackInSlot(machines[1].getInputSlot())),
            "running partner unchanged");
        require(host(0).setStoredEU(CHARGE), "bend charge");
        overlapping = true;
    }

    void verify() {
        require(
            overlapping && count(collector, null) == 11 && count(outlet, null) == 0 && count(inlet, null) == 5,
            "exact delivery");
        for (int i = 0; i < 2; i++) {
            require(
                count(inlet, FabricationSmoke.input(i)) == (i == 0 ? 3 : 2)
                    && count(collector, FabricationSmoke.output(i)) == (i == 0 ? 3 : 8)
                    && CHARGE - host(i).getStoredEU() == (i == 0 ? 16128 : 12800)
                    && machines[i].mMaxProgresstime == 0
                    && machines[i].getStackInSlot(machines[i].getInputSlot()) == null
                    && machines[i].getStackInSlot(machines[i].getOutputSlot()) == null,
                "no refill or extra cost");
        }
        System.out.println(
            "GTIE PASS: M1e direct wire then bend while drawing, one slot, 3 plates, 8 fine wires, 3/2 left, 16128+12800 EU, denied, stale and replay");
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE M1e " + reason);
    }
}
