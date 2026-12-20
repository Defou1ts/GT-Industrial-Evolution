package com.gtie.forge;

import static com.gtie.forge.SectionSmoke.count;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.network.PacketBuffer;
import net.minecraft.world.WorldServer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.BufferOffer.Row;
import com.gtie.forge.BufferOffer.Selection;

import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;
import io.netty.buffer.Unpooled;

/** Two receiving sections share one upstream buffer. Each Wiremill still needs its own load. */
final class SplitRouteSmoke {

    private static final int CHARGE = 32768;
    private final ToolSmoke.Tester owner;
    private final Pos origin;
    private final BaseMetaTileEntity source, producer, westMill, southMill;
    private final IInventory west, south, westCollector, southCollector;
    private boolean sent;

    static void receivers(WorldServer world, EntityPlayerMP player, int x, int y, int z) {
        SectionSmoke.place(world, x - 1, y, z, false);
        SectionSmoke.place(world, x, y, z + 1, false);
        MTEBasicMachine bender = FabricationSmoke.install(world, player, x - 2, y, z, 0);
        require(bender.setMainFacing(SOUTH), "west bender");
        bender.getBaseMetaTileEntity()
            .setFrontFacing(NORTH);
        bender.mItemTransfer = true;
        FabricationSmoke.install(world, player, x - 1, y, z - 1, 1).mItemTransfer = true;
        SectionSmoke.buffer(world, player, x - 2, y, z - 1);
        SectionSmoke.place(world, x - 2, y - 1, z - 1, false);

        bender = FabricationSmoke.install(world, player, x, y, z + 2, 0);
        require(bender.setMainFacing(SOUTH), "south bender");
        bender.mItemTransfer = true;
        MTEBasicMachine wire = FabricationSmoke.install(world, player, x + 1, y, z + 1, 1);
        require(wire.setMainFacing(EAST), "south mill");
        wire.getBaseMetaTileEntity()
            .setFrontFacing(SOUTH);
        wire.mItemTransfer = true;
        SectionSmoke.buffer(world, player, x + 1, y, z + 2);
        SectionSmoke.place(world, x + 1, y - 1, z + 2, false);
    }

    SplitRouteSmoke(WorldServer world, int x, int y, int z) {
        owner = new ToolSmoke.Tester(world, "M1h");
        owner.setPosition(x + .5, y + 1, z + .5);
        origin = new Pos(owner.dimension, x, y, z);
        source = SectionSmoke.emptySquare(world, owner, x + 1, y, z - 1, new MTEBasicMachine[2], false);
        receivers(world, owner, x, y, z);
        producer = (BaseMetaTileEntity) world.getTileEntity(x + 1, y, z);
        westMill = (BaseMetaTileEntity) world.getTileEntity(x - 1, y, z - 1);
        southMill = (BaseMetaTileEntity) world.getTileEntity(x + 1, y, z + 1);
        west = (IInventory) world.getTileEntity(x - 1, y, z);
        south = (IInventory) world.getTileEntity(x, y, z + 1);
        westCollector = (IInventory) world.getTileEntity(x - 2, y - 1, z - 1);
        southCollector = (IInventory) world.getTileEntity(x + 1, y - 1, z + 2);
        IInventory hopper = (IInventory) world.getTileEntity(x + 1, y + 1, z - 1);
        hopper.setInventorySlotContents(0, GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Copper, 3));
        hopper.markDirty();
    }

    private void load(BaseMetaTileEntity mill, int cycles) {
        FabricationPair machine = FabricationPair
            .bind(owner, new Pos(owner.dimension, mill.xCoord, mill.yCoord, mill.zCoord), mill);
        require(machine != null && machine.single == 1, "select mill");
        FabricationPlan plan = machine.preview();
        require(
            plan != null && plan.lanes[1].cycles == cycles && machine.confirm(plan) && mill.setStoredEU(CHARGE),
            "approve mill");
    }

    private BufferRoute open() {
        BufferRoute route = BufferRoute.bind(owner, origin, source);
        require(route != null && route.preview() != null && route.preview().branch != null, "split window");
        return route;
    }

    private Selection order(BufferRoute route) {
        Row row = route.preview().rows.get(0);
        return new Selection(
            row,
            2,
            route.preview()
                .sameSource(row),
            3);
    }

    private void checkDenied() {
        BufferRoute route = open();
        Selection split = order(route);
        southMill.setOwnerUuid(UUID.randomUUID());
        require(!route.confirm(split) && untouched(), "revoked second branch");
        southMill.setOwnerUuid(owner.getUniqueID());

        route = open();
        split = order(route);
        south.setInventorySlotContents(0, GTUtility.copyAmount(62, split.row.stack));
        require(
            !route.confirm(split) && count(source, null) == 6 && count(west, null) == 0 && count(south, null) == 62,
            "changed receiver");
        BufferRoute tight = open();
        require(
            !tight.confirm(order(tight)) && count(source, null) == 6
                && count(west, null) == 0
                && count(south, null) == 62,
            "no truncation");
        south.setInventorySlotContents(0, GTUtility.copyAmount(64, split.row.stack));
        south.setInventorySlotContents(1, FabricationSmoke.input(0));
        require(
            BufferRoute.bind(owner, origin, source)
                .preview() == null,
            "blocked branch");
        south.setInventorySlotContents(0, null);
        south.setInventorySlotContents(1, null);

        route = open();
        split = order(route);
        source.setInventorySlotContents(split.row.from, GTUtility.copyAmount(5, split.row.stack));
        require(
            !route.confirm(split) && count(source, null) == 5 && count(west, null) == 0 && count(south, null) == 0,
            "changed source");
        source.setInventorySlotContents(split.row.from, split.row.stack.copy());
        require(untouched(), "denials conserved");
    }

    private boolean untouched() {
        return count(source, FabricationSmoke.input(1)) == 6 && count(west, null) == 0 && count(south, null) == 0;
    }

    private void send() {
        BufferRoute route = open();
        BufferOffer page = route.preview();
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            BufferOffer copy = BufferOffer.read(buf, owner.dimension);
            require(
                copy != null && copy.target.equals(new Pos(origin.dimension, origin.x - 1, origin.y, origin.z))
                    && copy.branch.equals(new Pos(origin.dimension, origin.x, origin.y, origin.z + 1))
                    && copy.sameSource(copy.rows.get(0))
                        .same(page.sameSource(page.rows.get(0))),
                "addresses");
            buf.clear();
            buf.writeLong(7)
                .writeByte(0)
                .writeByte(2)
                .writeByte(5);
            require(page.request(3, 7, buf) == null, "overdraw");
            buf.setIndex(0, 11);
            buf.setByte(10, 0);
            require(page.request(3, 7, buf) == null, "zero");
            buf.setIndex(0, 11);
            buf.setByte(10, 3);
            require(page.request(3, 8, buf) == null, "stale window");
            buf.setIndex(0, 10);
            require(page.request(1, 7, buf) == null, "single request on split");
            buf.setIndex(0, 11);
            Selection request = page.request(3, 7, buf);
            require(request != null && route.confirm(request) && !route.confirm(request), "single debit and replay");
        } finally {
            buf.release();
        }
    }

    void tick(int tick) {
        if (tick == 80) load(producer, 3);
        if (sent || count(source, FabricationSmoke.input(1)) != 6) return;
        sent = true;
        checkDenied();
        send();
        require(
            count(source, null) == 1 && count(west, FabricationSmoke.input(1)) == 2
                && count(south, FabricationSmoke.input(1)) == 3,
            "actual split");
        load(westMill, 2);
        require(count(south, null) == 3 && southMill.getStoredEU() == 0, "other branch waits");
        load(southMill, 3);
    }

    void verify() {
        require(
            sent && count(source, null) == 1
                && count(source, FabricationSmoke.input(1)) == 1
                && count(west, null) == 0
                && count(south, null) == 0
                && count(westCollector, FabricationSmoke.output(1)) == 8
                && count(westCollector, null) == 8
                && count(southCollector, FabricationSmoke.output(1)) == 12
                && count(southCollector, null) == 12,
            "both deliveries");
        require(
            CHARGE - producer.getStoredEU() == 4800 && CHARGE - westMill.getStoredEU() == 12800
                && CHARGE - southMill.getStoredEU() == 19200,
            "native EU");
        System.out.println(
            "GTIE PASS: M1h 6 wires to 2+3, 1 kept, 8+12 fine, EU 4800+12800+19200, denial, full, stale, replay");
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError("GTIE M1h " + why);
    }
}
