package com.gtie.forge;

import static com.gtie.forge.SectionSmoke.count;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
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

/** Feed a dedicated Bender and Wiremill from the products of a single upstream square. */
final class AssignedRouteSmoke {

    private static final int CHARGE = 32768;
    private final ToolSmoke.Tester owner;
    private final Pos origin;
    private final BaseMetaTileEntity source, westBender, southMill;
    private final MTEBasicMachine[] first = new MTEBasicMachine[2];
    private final IInventory west, south, westCollector, southCollector;
    private boolean sent;

    static void receivers(WorldServer world, EntityPlayerMP player, int x, int y, int z) {
        SplitRouteSmoke.receivers(world, player, x, y, z);
        BaseMetaTileEntity west = (BaseMetaTileEntity) world.getTileEntity(x - 2, y, z);
        MTEBasicMachine bender = (MTEBasicMachine) west.getMetaTileEntity();
        bender.setInventorySlotContents(bender.getCircuitSlot(), GTUtility.getIntegratedCircuit(2));
    }

    AssignedRouteSmoke(WorldServer world, int x, int y, int z) {
        owner = new ToolSmoke.Tester(world, "M1i");
        owner.setPosition(x + .5, y + 1, z + .5);
        origin = new Pos(owner.dimension, x, y, z);
        source = SectionSmoke.emptySquare(world, owner, x + 1, y, z - 1, first, false);
        receivers(world, owner, x, y, z);
        westBender = (BaseMetaTileEntity) world.getTileEntity(x - 2, y, z);
        southMill = (BaseMetaTileEntity) world.getTileEntity(x + 1, y, z + 1);
        west = (IInventory) world.getTileEntity(x - 1, y, z);
        south = (IInventory) world.getTileEntity(x, y, z + 1);
        westCollector = (IInventory) world.getTileEntity(x - 2, y - 1, z - 1);
        southCollector = (IInventory) world.getTileEntity(x + 1, y - 1, z + 2);
        IInventory hopper = (IInventory) world.getTileEntity(x + 1, y + 1, z - 1);
        hopper.setInventorySlotContents(0, FabricationSmoke.input(0));
        hopper.setInventorySlotContents(1, GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Copper, 3));
    }

    private FabricationPair pair(TileEntity tile) {
        return FabricationPair.bind(owner, new Pos(origin.dimension, tile.xCoord, tile.yCoord, tile.zCoord), tile);
    }

    private BufferRoute open() {
        BufferRoute r = BufferRoute.bind(owner, origin, source);
        require(r != null && r.preview() != null && r.preview().branch != null, "branch page");
        return r;
    }

    private Selection choice(BufferOffer page) {
        for (Row a : page.rows) {
            for (Row b : page.branchRows) {
                if (a.stack.isItemEqual(FabricationSmoke.output(0)) && b.stack.isItemEqual(FabricationSmoke.input(1)))
                    return new Selection(a, 2, b, 3);
            }
        }
        throw new AssertionError("GTIE M1i missing pair");
    }

    private void checkLimits() {
        BufferOffer offer = open().preview();
        BufferOffer test = new BufferOffer(offer.target, true, offer.branch);
        Row plates = new Row(0, 0, GTUtility.copyAmount(64, FabricationSmoke.output(0)), 0);
        Row wire = new Row(1, 0, GTUtility.copyAmount(64, FabricationSmoke.input(1)), 0);
        test.rows.add(plates);
        test.branchRows.add(wire);
        require(
            test.suggested()
                .total() == 64 && test.accepts(new Selection(plates, 40, wire, 24))
                && !test.accepts(new Selection(plates, 40, wire, 25))
                && !test.accepts(new Selection(plates, 1, wire, 0))
                && !test.accepts(new Selection(wire, 1, plates, 1)),
            "total and side limits");
        test.rows.set(0, new Row(0, 0, FabricationSmoke.output(0), 63));
        test.branchRows.set(0, new Row(1, 0, GTUtility.copyAmount(1, wire.stack), 0));
        require(
            test.suggested()
                .total() == 2,
            "single remaining items");
    }

    private void checkDenied() {
        BufferRoute r = open();
        Selection order = choice(r.preview());
        southMill.setOwnerUuid(UUID.randomUUID());
        require(!r.confirm(order), "revoked branch");
        southMill.setOwnerUuid(owner.getUniqueID());
        r = open();
        order = choice(r.preview());
        source.setInventorySlotContents(order.second.from, GTUtility.copyAmount(5, order.second.stack));
        require(!r.confirm(order) && count(source, null) == 7, "second source changed");
        source.setInventorySlotContents(order.second.from, order.second.stack.copy());
        r = open();
        order = choice(r.preview());
        south.setInventorySlotContents(0, GTUtility.copyAmount(62, order.second.stack));
        require(!r.confirm(order) && count(south, null) == 62, "second destination changed");
        r = open();
        require(!r.confirm(choice(r.preview())) && count(south, null) == 62, "no partial credit");
        south.setInventorySlotContents(0, null);
        require(count(source, null) == 8 && count(west, null) == 0 && count(south, null) == 0, "no partial debit");

        // Each inlet can merge only its own product. Row zero refers to a different physical slot on each face.
        west.setInventorySlotContents(0, FabricationSmoke.output(0));
        south.setInventorySlotContents(0, FabricationSmoke.input(1));
        for (IInventory chest : new IInventory[] { west, south })
            chest.setInventorySlotContents(1, FabricationSmoke.input(0));
        BufferOffer restricted = open().preview();
        require(
            restricted.rows.size() == 1 && restricted.branchRows.size() == 1
                && restricted.accepts(choice(restricted))
                && !restricted.suggested()
                    .shared(),
            "independent inlet choices");
        for (IInventory chest : new IInventory[] { west, south }) {
            chest.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(1, null);
        }
    }

    private void send() {
        BufferRoute r = open();
        BufferOffer page = r.preview();
        Selection order = choice(page);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            require(
                copy != null && copy.accepts(choice(copy))
                    && !copy.suggested()
                        .shared(),
                "preview");
            packet.clear();
            int steel = page.rows.indexOf(order.row);
            int copper = page.branchRows.indexOf(order.second);
            packet.writeLong(7)
                .writeByte(steel)
                .writeByte(2)
                .writeByte(copper)
                .writeByte(3);
            for (int i = 0; i < 12; i++) {
                packet.setIndex(0, i);
                require(page.request(4, 7, packet) == null, "short request");
            }
            packet.setIndex(0, 12);
            require(
                page.request(2, 7, packet) == null && page.request(4, 8, packet) == null,
                "wrong operation or revision");
            for (int invalid : new int[] { 1 - copper, 255 }) {
                packet.setIndex(0, 12);
                packet.setByte(10, invalid);
                require(page.request(4, 7, packet) == null, "same slot or out of bounds");
            }
            packet.setByte(10, copper);
            packet.setIndex(0, 12);
            packet.setByte(11, 7);
            require(page.request(4, 7, packet) == null, "overdraw");
            packet.setIndex(0, 12);
            packet.setByte(11, 3);
            Selection command = page.request(4, 7, packet);
            require(command != null && r.confirm(command) && !r.confirm(command), "confirmed once");
        } finally {
            packet.release();
        }
    }

    void tick(int tick) {
        if (tick == 80) {
            FabricationPair p = pair(owner.worldObj.getTileEntity(origin.x + 1, origin.y, origin.z - 1));
            require(
                p.confirm(
                    p.preview()
                        .select(2, 3)),
                "source approval");
            for (MTEBasicMachine m : first)
                require(((BaseMetaTileEntity) m.getBaseMetaTileEntity()).setStoredEU(CHARGE), "power");
        }
        if (sent || count(source, null) != 8) return;
        sent = true;
        checkLimits();
        checkDenied();
        send();
        require(
            count(west, null) == 2 && count(west, FabricationSmoke.output(0)) == 2
                && count(south, null) == 3
                && count(south, FabricationSmoke.input(1)) == 3
                && count(source, null) == 3,
            "both deliveries");
        FabricationPair bend = pair(westBender);
        FabricationPlan plan = bend.preview();
        require(
            plan.lanes[0].cycles == 1 && bend.confirm(plan)
                && westBender.setStoredEU(CHARGE)
                && count(south, null) == 3
                && southMill.getStoredEU() == 0,
            "first approval");
        FabricationPair draw = pair(southMill);
        plan = draw.preview();
        require(plan.lanes[1].cycles == 3 && draw.confirm(plan) && southMill.setStoredEU(CHARGE), "second approval");
    }

    void verify() {
        ItemStack product = GTOreDictUnificator.get(OrePrefixes.plateDouble, Materials.Steel, 1);
        require(
            sent && count(source, null) == 3
                && count(source, FabricationSmoke.input(1)) == 3
                && count(west, null) == 0
                && count(south, null) == 0
                && count(westCollector, null) == 1
                && count(westCollector, product) == 1
                && count(southCollector, null) == 12
                && count(southCollector, FabricationSmoke.output(1)) == 12,
            "production");
        require(
            CHARGE - first[0].getBaseMetaTileEntity()
                .getStoredEU() == 10752 && CHARGE
                    - first[1].getBaseMetaTileEntity()
                        .getStoredEU()
                    == 4800
                && CHARGE - westBender.getStoredEU() == 21504
                && CHARGE - southMill.getStoredEU() == 19200,
            "GT cost");
        System.out.println(
            "GTIE PASS: M1i 2 plates west, 3 wires south, 3 retained, 1 double and 12 fine, EU 10752+4800+21504+19200, stale, denied, capacity and replay");
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError("GTIE M1i " + why);
    }
}
