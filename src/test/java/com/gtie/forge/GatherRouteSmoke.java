package com.gtie.forge;

import static com.gtie.forge.SectionSmoke.count;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.BufferOffer.Selection;

import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;
import io.netty.buffer.Unpooled;

/** The north and east producers each fill slot zero. One approval supplies a third square. */
final class GatherRouteSmoke {

    private static final int CHARGE = 32768;
    private final ToolSmoke.Tester owner;
    private final Pos origin;
    private final BaseMetaTileEntity north, east, plateMachine, wireMachine, bender, mill;
    private final TileEntityChest inlet;
    private final IInventory collector;
    private boolean sent;

    static void install(WorldServer world, EntityPlayerMP owner, int x, int y, int z) {
        MTEBasicMachine[] target = new MTEBasicMachine[2];
        SectionSmoke.emptySquare(world, owner, x, y, z, target, true);
        require(world.setBlockToAir(x, y + 1, z), "expose inlet");
        target[0].setInventorySlotContents(target[0].getCircuitSlot(), GTUtility.getIntegratedCircuit(2));

        SectionSmoke.place(world, x - 1, y, z - 2, false);
        MTEBasicMachine bend = FabricationSmoke.install(world, owner, x - 1, y, z - 1, 0);
        MTEBasicMachine draw = FabricationSmoke.install(world, owner, x, y, z - 2, 1);
        require(bend.setMainFacing(WEST) && draw.setMainFacing(EAST), "north faces");
        draw.getBaseMetaTileEntity()
            .setFrontFacing(SOUTH);
        bend.mItemTransfer = draw.mItemTransfer = true;
        SectionSmoke.buffer(world, owner, x, y, z - 1);

        SectionSmoke.place(world, x + 2, y, z + 1, false);
        bend = FabricationSmoke.install(world, owner, x + 1, y, z + 1, 0);
        draw = FabricationSmoke.install(world, owner, x + 2, y, z, 1);
        require(bend.setMainFacing(SOUTH) && draw.setMainFacing(EAST), "east faces");
        bend.getBaseMetaTileEntity()
            .setFrontFacing(NORTH);
        bend.mItemTransfer = draw.mItemTransfer = true;
        SectionSmoke.buffer(world, owner, x + 1, y, z);
    }

    GatherRouteSmoke(WorldServer world, int x, int y, int z) {
        owner = new ToolSmoke.Tester(world, "M1j");
        owner.setPosition(x + .5, y + 1, z + .5);
        origin = new Pos(owner.dimension, x, y, z);
        install(world, owner, x, y, z);
        north = (BaseMetaTileEntity) world.getTileEntity(x, y, z - 1);
        east = (BaseMetaTileEntity) world.getTileEntity(x + 1, y, z);
        plateMachine = (BaseMetaTileEntity) world.getTileEntity(x - 1, y, z - 1);
        wireMachine = (BaseMetaTileEntity) world.getTileEntity(x + 2, y, z);
        bender = (BaseMetaTileEntity) world.getTileEntity(x - 1, y, z);
        mill = (BaseMetaTileEntity) world.getTileEntity(x, y, z + 1);
        inlet = (TileEntityChest) world.getTileEntity(x, y, z);
        collector = (IInventory) world.getTileEntity(x - 1, y - 1, z + 1);
        SectionSmoke.place(world, x - 1, y + 1, z - 2, true)
            .setInventorySlotContents(0, FabricationSmoke.input(0));
        SectionSmoke.place(world, x + 2, y + 1, z + 1, true)
            .setInventorySlotContents(0, GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Copper, 3));
    }

    private void approve(TileEntity tile, int lane) {
        FabricationPair pair = FabricationPair
            .bind(owner, new Pos(owner.dimension, tile.xCoord, tile.yCoord, tile.zCoord), tile);
        require(pair != null && pair.single == lane, "bind " + lane);
        FabricationPlan plan = pair.preview();
        require(plan != null && pair.confirm(plan), "load " + lane);
    }

    private BufferRoute open() {
        BufferRoute r = BufferRoute.gather(owner, origin, inlet);
        require(
            r != null && r.preview() != null
                && r.preview()
                    .gathering(),
            "collection page");
        return r;
    }

    private boolean intact() {
        return count(north, FabricationSmoke.output(0)) == 2 && count(east, FabricationSmoke.input(1)) == 6
            && count(inlet, null) == 0;
    }

    private void checkDenied() {
        BufferRoute r = open();
        Selection order = r.preview()
            .suggested();
        east.setOwnerUuid(UUID.randomUUID());
        require(!r.confirm(order) && intact(), "revoked second source");
        east.setOwnerUuid(owner.getUniqueID());
        r = open();
        order = r.preview()
            .suggested();
        east.setInventorySlotContents(order.second.from, GTUtility.copyAmount(5, order.second.stack));
        require(
            !r.confirm(order) && count(east, null) == 5 && count(north, null) == 2 && count(inlet, null) == 0,
            "stale second source");
        east.setInventorySlotContents(order.second.from, FabricationSmoke.output(0));
        require(
            BufferRoute.gather(owner, origin, inlet)
                .preview() == null,
            "identical materials");
        east.setInventorySlotContents(order.second.from, order.second.stack.copy());

        r = open();
        order = r.preview()
            .suggested();
        inlet.setInventorySlotContents(1, FabricationSmoke.input(0));
        require(
            !r.confirm(order) && count(inlet, FabricationSmoke.input(0)) == 2
                && BufferRoute.gather(owner, origin, inlet)
                    .preview() == null,
            "last free slot cannot hold both");
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(63, order.row.stack));
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(62, order.second.stack));
        r = open();
        Selection topUp = r.preview()
            .suggested();
        require(topUp.count == 1 && topUp.row.to == 1 && topUp.extra == 2 && topUp.second.to == 0, "merge limits");
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(64, order.second.stack));
        require(!r.confirm(topUp) && count(inlet, null) == 127, "full second slot");
        inlet.setInventorySlotContents(0, null);
        inlet.setInventorySlotContents(1, null);
        require(intact(), "no partial debit");
    }

    private void send() {
        BufferRoute route = open();
        BufferOffer page = route.preview();
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            BufferOffer copy = BufferOffer.read(buf, owner.dimension);
            require(
                copy != null && copy.target.equals(origin)
                    && copy.firstSource.equals(new Pos(owner.dimension, origin.x, origin.y, origin.z - 1))
                    && copy.branch.equals(new Pos(owner.dimension, origin.x + 1, origin.y, origin.z)),
                "addresses");
            Selection both = copy.suggested();
            require(
                both.row.from == 0 && both.second.from == 0
                    && !copy.splitsStack(both)
                    && both.count == 2
                    && both.extra == 6
                    && copy.secondSlot(both.row, both.second) == 1,
                "distinct slots");
            buf.clear();
            buf.writeLong(7)
                .writeByte(0)
                .writeByte(2)
                .writeByte(0)
                .writeByte(3);
            for (int id = 1; id <= 4; id++) require(page.request(id, 7, buf) == null, "operation");
            require(page.request(5, 8, buf) == null, "revision");
            buf.setIndex(0, 12);
            buf.setByte(10, 1);
            require(page.request(5, 7, buf) == null, "unquoted index");
            buf.setIndex(0, 12);
            buf.setByte(10, 0);
            buf.setByte(11, 7);
            require(page.request(5, 7, buf) == null, "overdraw");
            buf.setIndex(0, 12);
            buf.setByte(11, 3);
            Selection request = page.request(5, 7, buf);
            require(request != null && route.confirm(request) && !route.confirm(request), "one approval");
        } finally {
            buf.release();
        }
    }

    void tick(int tick) {
        if (tick == 80) {
            approve(plateMachine, 0);
            approve(wireMachine, 1);
            require(plateMachine.setStoredEU(CHARGE) && wireMachine.setStoredEU(CHARGE), "producer charge");
        }
        if (sent || !intact()) return;
        sent = true;
        checkDenied();
        send();
        require(
            count(north, null) == 0 && count(east, null) == 3
                && count(inlet, FabricationSmoke.output(0)) == 2
                && count(inlet, FabricationSmoke.input(1)) == 3
                && bender.getStoredEU() == 0
                && mill.getStoredEU() == 0,
            "delivered, processing still pending");
        approve(inlet, -1);
        require(bender.setStoredEU(CHARGE) && mill.setStoredEU(CHARGE), "receiver charge");
    }

    void verify() {
        ItemStack product = GTOreDictUnificator.get(OrePrefixes.plateDouble, Materials.Steel, 1);
        require(
            sent && count(north, null) == 0
                && count(east, FabricationSmoke.input(1)) == 3
                && count(inlet, null) == 0
                && count(collector, product) == 1
                && count(collector, FabricationSmoke.output(1)) == 12
                && count(collector, null) == 13,
            "production");
        require(
            CHARGE - plateMachine.getStoredEU() == 10752 && CHARGE - wireMachine.getStoredEU() == 4800
                && CHARGE - bender.getStoredEU() == 21504
                && CHARGE - mill.getStoredEU() == 19200,
            "native EU");
        System.out.println(
            "GTIE PASS: M1j 2 plates north + 3 wires east, 3 kept, 1 double and 12 fine, EU 10752+4800+21504+19200, denied, stale, capacity and replay");
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError("GTIE M1j " + why);
    }
}
