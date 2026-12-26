package com.gtie.forge;

import static com.gtie.forge.SectionSmoke.count;
import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.UP;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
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

    private Selection goals(BufferRoute route, int machine) {
        BufferOffer offer = route.preview();
        return Selection
            .supply(offer.rows.get(0), machine, machine == 0 ? 1 : 10, offer.branchRows.get(0), machine == 0 ? 10 : 1);
    }

    private Selection requestGoals(BufferOffer page) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            int size = buf.writerIndex();
            BufferOffer copy = BufferOffer.read(buf, owner.dimension);
            require(
                size < 16384 && copy != null && copy.gatherMachine(copy.rows.get(0), copy.branchRows.get(0)) == 0,
                "two source recipe tables");
            buf.setIndex(0, size - 1);
            require(BufferOffer.read(buf, owner.dimension) == null, "truncated second quote");
            buf.setIndex(0, size);
            buf.writeByte(1);
            require(BufferOffer.read(buf, owner.dimension) == null, "trailing recipe");
            buf.clear();
            buf.writeLong(43)
                .writeByte(0)
                .writeByte(0)
                .writeByte(1)
                .writeByte(0)
                .writeByte(10);
            require(
                page.request(7, 43, buf) == null && page.request(11, 42, buf) == null,
                "wrong command or stale revision");
            buf.setIndex(0, 12);
            require(page.request(11, 43, buf) == null, "missing second target");
            buf.setIndex(0, 13);
            buf.writeByte(9);
            require(page.request(11, 43, buf) == null, "no injected debit");
            for (int[] edit : new int[][] { { 8, 1 }, { 9, 2 }, { 10, 0 }, { 10, 2 }, { 11, 1 }, { 12, 29 } }) {
                buf.setIndex(0, 13);
                int original = buf.getUnsignedByte(edit[0]);
                buf.setByte(edit[0], edit[1]);
                require(page.request(11, 43, buf) == null, "bad source, machine or quantity");
                buf.setByte(edit[0], original);
            }
            buf.setIndex(0, 13);
            return page.request(11, 43, buf);
        } finally {
            buf.release();
        }
    }

    private void checkGoals() {
        ItemStack plates = north.getStackInSlot(0)
            .copy(),
            wires = east.getStackInSlot(0)
                .copy();
        try {
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
            BufferRoute route = open();
            Selection order = requestGoals(route.preview());
            require(order != null && order.count == 1 && order.extra == 2, "two shortfalls");
            BufferRoute denied = open();
            Selection proposal = goals(denied, 0);
            east.setOwnerUuid(UUID.randomUUID());
            try {
                require(!denied.confirm(proposal), "lost second source rights");
            } finally {
                east.setOwnerUuid(owner.getUniqueID());
            }
            for (BaseMetaTileEntity source : new BaseMetaTileEntity[] { north, east }) {
                BufferRoute stale = open();
                proposal = goals(stale, 0);
                ItemStack stack = source.getStackInSlot(0);
                stack.stackSize--;
                require(!stale.confirm(proposal), "changed source cancels both");
                stack.stackSize++;
            }
            require(
                count(north, null) == 2 && count(east, null) == 6 && count(inlet, null) == 2,
                "failed approval kept all balances");
            require(
                route.confirm(order) && !route.confirm(order)
                    && count(north, plates) == 1
                    && count(east, wires) == 4
                    && count(inlet, plates) == 2
                    && count(inlet, wires) == 3,
                "one collection from equal slot indices");
            FabricationPair receiver = FabricationPair.bind(owner, origin, inlet);
            receiver.transfer = FabricationUI.INSTANCE.takeTransfer(owner);
            FabricationPlan plan = receiver.openingPreview()
                .goalRoute();
            require(
                plan != null && plan.target(0) == 1
                    && plan.target(1) == 10
                    && plan.select(1, 3)
                        .inputs() == 5
                    && FabricationUI.INSTANCE.takeTransfer(owner) == null,
                "both goals carried once");
            BufferRoute enough = open();
            require(!enough.confirm(goals(enough, 0)), "no repeat when both supplied");
            // Exchange the producers. The wire is now fully supplied and stays untouched.
            north.setInventorySlotContents(0, wires.copy());
            east.setInventorySlotContents(0, plates.copy());
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            BufferRoute reverse = open();
            proposal = goals(reverse, 1);
            require(
                proposal.count == 0 && proposal.extra == 1
                    && reverse.confirm(proposal)
                    && count(north, wires) == 6
                    && count(east, plates) == 1
                    && count(inlet, plates) == 2
                    && count(inlet, wires) == 3,
                "reverse with one covered");
            require(FabricationUI.INSTANCE.takeTransfer(owner) != null, "reverse proposal");
            require(bender.getStoredEU() == 0 && mill.getStoredEU() == 0, "no implicit load");
        } finally {
            north.setInventorySlotContents(0, plates);
            east.setInventorySlotContents(0, wires);
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
        }
        require(intact(), "fixture restored");
        System.out.println("GTIE PASS: M1x two sources, 1+2, reverse, covered, stale, denied, malformed and replay");
    }

    private void checkPresetPacket(BufferOffer page) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int size = packet.writerIndex();
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            require(
                copy != null && copy.preset != null
                    && copy.preset.machine == page.preset.machine
                    && copy.preset.count == page.preset.count
                    && copy.preset.extra == page.preset.extra
                    && copy.preset.cycles(0) == 1
                    && copy.preset.cycles(1) == 3,
                "saved sources round trip");
            for (int offset = 5; offset > 0; offset--) {
                int index = size - offset;
                int before = packet.getUnsignedByte(index);
                packet.setByte(index, offset > 2 ? 255 : 0);
                packet.readerIndex(0);
                require(BufferOffer.read(packet, owner.dimension) == null, "invalid saved source, machine or cycles");
                packet.setByte(index, before);
            }
            packet.setIndex(0, size - 1);
            require(BufferOffer.read(packet, owner.dimension) == null, "short saved collection");
            packet.clear();
            packet.writeLong(43);
            require(page.request(9, 42, packet) == null, "expired collection");
            packet.readerIndex(0);
            require(page.request(9, 43, packet) == page.preset, "approve server proposal");
            packet.readerIndex(0);
            packet.writeByte(1);
            require(page.request(9, 43, packet) == null, "no client quantity");
        } finally {
            packet.release();
        }
    }

    private void checkLocalRefill(ItemStack plates, ItemStack wires, NBTTagCompound personal) {
        ItemStack[] bag = owner.inventory.mainInventory, original = bag.clone();
        NBTTagCompound saved = personal.getCompoundTag(FabricationPreset.KEY);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int i = 0; i < bag.length; i++) if (i != owner.inventory.currentItem) bag[i] = null;
            inlet.setInventorySlotContents(1, null);
            for (int test = 0; test <= 12; test++) {
                int steel = test == 11 ? 4 : test == 12 ? 2 : test == 10 ? 1 : 0;
                int copper = test == 9 ? 0 : 1;
                inlet.setInventorySlotContents(0, copper == 0 ? null : GTUtility.copyAmount(copper, wires));
                inlet.setInventorySlotContents(7, steel == 0 ? null : GTUtility.copyAmount(steel, plates));
                bag[9] = GTUtility.copyAmount(1, plates);
                bag[10] = GTUtility.copyAmount(3, plates);
                bag[11] = GTUtility.copyAmount(test == 0 ? 1 : 6, wires);
                FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
                if (test == 12)
                    require(pair.openingForTool() != null && pair.materials() == null, "keep smaller editor");
                pair.preferRefill = true;
                require(pair.openingForTool() == null && pair.canViewMaterials(owner), "local refill " + test);
                MaterialList list = pair.materials();
                require(
                    list.local() && list.deposit == (test != 0)
                        && list.toDeposit(0) == Math.max(0, 2 - steel)
                        && list.toDeposit(1) == 3 - copper,
                    "saved pair shortfall");
                packet.clear();
                list.write(packet);
                MaterialList display = MaterialList.read(packet, owner.dimension);
                require(
                    display != null && display.local()
                        && display.deposit == list.deposit
                        && display.pocket[0] == 4
                        && display.staged(0) == steel
                        && display.staged(1) == copper
                        && display.transferCount() == list.transferCount()
                        && display.energy(0) == list.energy(0),
                    "local quote round trip");
                if (test == 0) {
                    packet.readerIndex(0);
                    packet.setByte(1, packet.getUnsignedByte(1) | 1);
                    require(MaterialList.read(packet, owner.dimension) == null, "no unfunded approval");
                    packet.clear();
                    list.write(packet);
                    packet.writerIndex(packet.writerIndex() - 1);
                    require(MaterialList.read(packet, owner.dimension) == null, "truncated local quote");
                }
                if (test == 1) personal.removeTag(FabricationPreset.KEY);
                if (test == 2) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 3) bag[10] = GTUtility.copyAmount(4, plates);
                if (test == 4) inlet.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
                if (test == 5) inlet.setInventorySlotContents(7, GTUtility.copyAmount(1, wires));
                if (test == 6) bag[11] = GTUtility.copyAmount(5, wires);
                if (test == 7) owner.inventory.setItemStack(wires.copy());
                if (test == 8) inlet.setInventorySlotContents(7, GTUtility.copyAmount(1, plates));
                int before = count(owner.inventory, plates), wireCount = count(owner.inventory, wires);
                int held = count(inlet, plates), stored = count(inlet, wires);
                boolean accept = test >= 9;
                require(pair.deposit(list) == accept && !pair.deposit(list), "local recheck and replay " + test);
                int add = accept ? list.toDeposit(0) : 0, extra = accept ? list.toDeposit(1) : 0;
                require(
                    count(owner.inventory, plates) == before - add && count(owner.inventory, wires) == wireCount - extra
                        && count(inlet, plates) == held + add
                        && count(inlet, wires) == stored + extra
                        && count(north, plates) == 2
                        && count(east, wires) == 6,
                    "local conservation");
                FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
                require((receipt != null) == accept, "local receipt");
                if (accept) {
                    FabricationPair next = FabricationPair.bind(owner, origin, inlet);
                    next.transfer = receipt;
                    FabricationPlan page = next.openingForTool();
                    FabricationPreset preset = next.preset(page);
                    require(preset.fromTransfer() && preset.bend == 1 && preset.wire == 3, "separate local load");
                    personal.removeTag(FabricationPreset.KEY);
                    require(
                        !next.confirm(
                            preset.route(page)
                                .select(1, 3))
                            && count(inlet, null) == held + stored + add + extra,
                        "preset revoked after deposit");
                }
                inlet.setInventorySlotContents(1, null);
                owner.inventory.setItemStack(null);
                bender.setOwnerUuid(owner.getUniqueID());
                personal.setTag(FabricationPreset.KEY, saved);
            }
            checkGuardedDeposit(wires, plates, personal, packet);
            checkMultiples(plates, wires, personal, saved, packet);
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(7, wires));
            inlet.setInventorySlotContents(7, GTUtility.copyAmount(4, plates));
            checkExtension(wires, false, packet);
            System.out
                .println("GTIE PASS: M1bx local refill, empty, reversed, spare, split bag, rights, packet and replay");
        } finally {
            packet.release();
            System.arraycopy(original, 0, bag, 0, bag.length);
            owner.inventory.setItemStack(null);
            personal.setTag(FabricationPreset.KEY, saved);
            bender.setOwnerUuid(owner.getUniqueID());
            for (int slot : new int[] { 0, 1, 7 }) inlet.setInventorySlotContents(slot, null);
        }
    }

    private void checkMultiples(ItemStack plates, ItemStack wires, NBTTagCompound personal, NBTTagCompound saved,
        PacketBuffer packet) {
        ItemStack[] bag = owner.inventory.mainInventory;
        IInventory outlet = (IInventory) owner.worldObj.getTileEntity(origin.x - 1, origin.y, origin.z + 1);
        require(count(outlet, null) == 0, "empty output buffer");
        for (int test = 0; test < 6; test++) {
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
            inlet.setInventorySlotContents(7, GTUtility.copyAmount(1, plates));
            bag[9] = GTUtility.copyAmount(1, plates);
            bag[10] = GTUtility.copyAmount(12, plates);
            bag[11] = GTUtility.copyAmount(19, wires);
            FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
            pair.preferRefill = true;
            require(pair.openingForTool() == null && pair.canViewMaterials(owner), "repeat offer");
            MaterialList list = pair.materials();
            // Six repetitions would produce 72 fine wires in one stack.
            require(list.batchLimit == 5 && list.batches(6) == null && list.batches(0) == null, "output stack cap");
            packet.clear();
            list.write(packet);
            MaterialList copy = MaterialList.read(packet, owner.dimension);
            require(
                copy != null && copy.batchLimit == 5
                    && copy.batches(2)
                        .transferCount() == 8
                    && copy.batches(5).stock.required[1] == 60
                    && copy.transferCount() == 3,
                "repeat quote");
            packet.readerIndex(0);
            packet.setByte(packet.writerIndex() - 7, 6);
            require(MaterialList.read(packet, owner.dimension) == null, "inflated limit");
            if (test == 0) bag[10] = GTUtility.copyAmount(11, plates);
            if (test == 1) bender.setOwnerUuid(UUID.randomUUID());
            if (test == 2) {
                // Still enough space for one saved pair, but not for two.
                for (int i = 1; i < BufferOffer.SLOTS; i++)
                    outlet.setInventorySlotContents(i, GTUtility.copyAmount(52, FabricationSmoke.output(1)));
                require(PresetRefill.local(pair, owner, inlet) != null, "single order still fits");
            }
            int amount = test == 3 ? 6 : test == 5 ? 5 : 2;
            int before = count(owner.inventory, plates);
            boolean accept = test >= 4;
            require(pair.deposit(list, amount) == accept && !pair.deposit(list, 1), "repeat validation " + test);
            for (int i = 1; i < BufferOffer.SLOTS; i++) outlet.setInventorySlotContents(i, null);
            bender.setOwnerUuid(owner.getUniqueID());
            int steel = accept ? 2 * amount : 1, copper = accept ? 3 * amount : 1;
            require(
                count(inlet, plates) == steel && count(inlet, wires) == copper
                    && count(owner.inventory, plates) == before + 1 - steel
                    && count(owner.inventory, wires) == 20 - copper,
                "inventory and inlet conservation");
            FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
            require((receipt != null) == accept, "batch receipt");
            if (!accept) continue;
            FabricationPair next = FabricationPair.bind(owner, origin, inlet);
            next.transfer = receipt;
            FabricationPlan page = next.openingForTool();
            FabricationPreset review = next.preset(page);
            require(
                review.fromTransfer() && review.bend == amount
                    && review.wire == 3 * amount
                    && saved.equals(personal.getCompoundTag(FabricationPreset.KEY)),
                "scaled proposal only");
            FabricationPlan load = review.route(page)
                .select(review.bend, review.wire);
            personal.removeTag(FabricationPreset.KEY);
            require(!next.confirm(load) && count(inlet, null) == steel + copper, "revoked repeated order");
            personal.setTag(FabricationPreset.KEY, saved);
        }
        System.out.println("GTIE PASS: M1bz saved multiples, outlet, packet, ownership, inventory and replay");
    }

    private void checkGatherStock(ItemStack plates, ItemStack wires, NBTTagCompound personal) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        NBTTagCompound saved = personal.getCompoundTag(FabricationPreset.KEY);
        long pressEU = bender.getStoredEU(), millEU = mill.getStoredEU();
        ItemStack a = inlet.getStackInSlot(0), b = inlet.getStackInSlot(1);
        try {
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
            inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, plates));
            north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
            east.setInventorySlotContents(0, null);
            BufferRoute route = BufferRoute.gather(owner, origin, inlet);
            require(route != null && route.preview() == null, "empty second supplier");
            GatherStock stock = route.watch();
            require(
                stock != null && !stock.manual
                    && stock.missing(0) == 1
                    && stock.missing(1) == 1
                    && stock.held[0] == 1
                    && stock.first[1] == 1
                    && stock.second[0] == 0,
                "inlet counted once even with an empty supplier");
            stock.write(packet);
            GatherStock copy = GatherStock.read(packet);
            require(
                copy != null && !packet.isReadable()
                    && copy.missing(1) == 1
                    && copy.sides[0] == SOUTH.ordinal()
                    && copy.sides[1] == WEST.ordinal(),
                "stock codec");
            packet.setIndex(0, 26);
            require(GatherStock.read(packet) == null, "short stock reading");
            packet.setIndex(0, 27);
            packet.setShort(18, 1729);
            require(GatherStock.read(packet) == null, "oversized stock reading");
            for (BaseMetaTileEntity host : new BaseMetaTileEntity[] { north, east, bender }) {
                host.setOwnerUuid(UUID.randomUUID());
                require(route.sample(owner) == null && route.review(owner) == null, "revoked stock access");
                host.setOwnerUuid(owner.getUniqueID());
            }
            personal.removeTag(FabricationPreset.KEY);
            require(route.sample(owner) == null && route.review(owner) == null, "missing pair");
            personal.setTag(FabricationPreset.KEY, saved);
            inlet.setInventorySlotContents(2, plates.copy());
            require(route.sample(owner) == null, "duplicate inlet material is ambiguous");
            inlet.setInventorySlotContents(2, null);
            east.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            east.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
            stock = route.sample(owner);
            require(
                stock != null && !stock.shortOfStock() && stock.total(1) == 3 && stock.total(0) == 2,
                "both producers counted, no missing material even when fragmented");
            east.setInventorySlotContents(1, null);
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            BufferRoute fresh = route.review(owner);
            require(
                fresh != null && fresh.preview().preset != null
                    && fresh.watch() == null
                    && route.preview() == null
                    && !route.confirm(fresh.preview().preset)
                    && count(inlet, null) == 2
                    && count(north, null) == 2
                    && count(east, null) == 1
                    && bender.getStoredEU() == pressEU
                    && mill.getStoredEU() == millEU,
                "restock needs a new review, monitor cannot spend");
            north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
            require(!fresh.confirm(fresh.preview().preset) && count(inlet, null) == 2, "stale replacement quote");
            BufferRoute partial = open();
            stock = partial.watch();
            require(
                stock != null && stock.manual
                    && stock.missing(0) == 0
                    && stock.missing(1) == 1
                    && partial.review(owner)
                        .preview()
                        .suggested() != null,
                "manual alternative survives shortage");
        } finally {
            packet.release();
            north.setOwnerUuid(owner.getUniqueID());
            east.setOwnerUuid(owner.getUniqueID());
            bender.setOwnerUuid(owner.getUniqueID());
            personal.setTag(FabricationPreset.KEY, saved);
            inlet.setInventorySlotContents(0, a);
            inlet.setInventorySlotContents(1, b);
            inlet.setInventorySlotContents(2, null);
            north.setInventorySlotContents(0, plates.copy());
            east.setInventorySlotContents(0, wires.copy());
            east.setInventorySlotContents(1, null);
        }
        System.out.println("GTIE PASS: M1cs missing stock, two sources, single inlet credit, rights, fresh quote");
    }

    private void checkFragmented(ItemStack plates, ItemStack wires, NBTTagCompound personal) {
        NBTTagCompound saved = personal.getCompoundTag(FabricationPreset.KEY);
        ItemStack first = inlet.getStackInSlot(0), second = inlet.getStackInSlot(1);
        long pressEU = bender.getStoredEU(), wireEU = mill.getStoredEU();
        try {
            // Each supplier alone is insufficient. Material identity cannot be inferred from the slot number.
            for (int test = 0; test < 10; test++) {
                boolean credit = test == 9;
                inlet.setInventorySlotContents(0, credit ? GTUtility.copyAmount(1, plates) : null);
                inlet.setInventorySlotContents(1, null);
                north.setInventorySlotContents(0, GTUtility.copyAmount(1, credit ? wires : plates));
                north.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
                east.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
                east.setInventorySlotContents(1, GTUtility.copyAmount(2, wires));
                BufferRoute route = open();
                BufferOffer page = route.preview();
                require(
                    page.preset == null && !page.combinations.isEmpty()
                        && page.combinations.get(0)
                            .pairedLots()
                        && route.watch() == null,
                    "fragmented proposal " + test);
                Selection order = test == 8 ? mixedRequest(page, 0, 0, 1, 12) : mixedRequest(page, 0, -1, 0, 0);
                require(order.count == (credit ? 1 : 2) && order.extra == 3, "exact split");
                if (test == 0) north.setOwnerUuid(UUID.randomUUID());
                if (test == 1) east.setOwnerUuid(UUID.randomUUID());
                if (test == 2) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 3) east.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
                if (test == 4) north.setInventorySlotContents(1, null);
                if (test == 5) inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, plates));
                if (test == 6) personal.removeTag(FabricationPreset.KEY);
                int a = count(north, null), b = count(east, null), c = count(inlet, null);
                boolean ok = test >= 7;
                require(route.confirm(order) == ok && !route.confirm(order), "fragmented approval " + test);
                require(
                    count(north, null) == a - (ok ? 2 : 0) && count(east, null) == b - (ok ? credit ? 2 : 3 : 0)
                        && count(inlet, null) == (ok ? 5 : c)
                        && bender.getStoredEU() == pressEU
                        && mill.getStoredEU() == wireEU,
                    "all or nothing across both buffers " + test);
                FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
                require((receipt != null) == ok, "no receipt on rejection");
                if (ok) {
                    require(
                        count(inlet, plates) == 2 && count(inlet, wires) == 3 && count(east, wires) == (credit ? 1 : 0),
                        "credited once and exact surplus");
                    FabricationPair receiver = FabricationPair.bind(owner, origin, inlet);
                    receiver.transfer = receipt;
                    FabricationPlan next = receiver.openingForTool();
                    if (test == 8) {
                        FabricationPlan goals = next.goalRoute();
                        require(
                            goals != null && goals.target(0) == 1 && goals.target(1) == 12,
                            "manual product targets need approval");
                    } else {
                        FabricationPreset proposal = receiver.preset(next);
                        require(
                            proposal.fromTransfer() && proposal.bend == 1 && proposal.wire == 3,
                            "fresh preset load requires approval " + test);
                    }
                }
                north.setOwnerUuid(owner.getUniqueID());
                east.setOwnerUuid(owner.getUniqueID());
                bender.setOwnerUuid(owner.getUniqueID());
                personal.setTag(FabricationPreset.KEY, saved);
            }
        } finally {
            north.setOwnerUuid(owner.getUniqueID());
            east.setOwnerUuid(owner.getUniqueID());
            bender.setOwnerUuid(owner.getUniqueID());
            personal.setTag(FabricationPreset.KEY, saved);
            inlet.setInventorySlotContents(0, first);
            inlet.setInventorySlotContents(1, second);
            north.setInventorySlotContents(0, plates.copy());
            north.setInventorySlotContents(1, null);
            east.setInventorySlotContents(0, wires.copy());
            east.setInventorySlotContents(1, null);
        }
        System.out.println("GTIE PASS: M1ct fragmented 2+3, partial inlet, manual, rights, stale slots and replay");
    }

    private void checkGatherPower(ItemStack plates, ItemStack wires, NBTTagCompound personal) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        NBTTagCompound saved = personal.getCompoundTag(FabricationPreset.KEY);
        long bendEU = bender.getStoredEU(), wireEU = mill.getStoredEU();
        ItemStack first = inlet.getStackInSlot(0), second = inlet.getStackInSlot(1);
        try {
            for (int test = 0; test < 8; test++) {
                boolean reverse = test == 7;
                inlet.setInventorySlotContents(0, null);
                inlet.setInventorySlotContents(1, null);
                north.setInventorySlotContents(
                    0,
                    reverse ? GTUtility.copyAmount(6, wires) : GTUtility.copyAmount(4, plates));
                east.setInventorySlotContents(
                    0,
                    reverse ? GTUtility.copyAmount(4, plates) : GTUtility.copyAmount(6, wires));
                require(bender.setStoredEU(CHARGE) && mill.setStoredEU(CHARGE), "charged receiver");
                BufferRoute route = open();
                BufferOffer page = route.preview();
                BatchPower.Sample sample = route.gatherPower(owner);
                require(
                    sample != null && sample.press.stored == CHARGE
                        && sample.mill.stored == CHARGE
                        && sample.mill.required(3, 1600) == 7296
                        && sample.mill.batches(3, 6400, 2) == 1,
                    "separate reserves and last GT start");
                packet.clear();
                packet.writeLong(29)
                    .writeByte(1);
                require(page.request(BufferOffer.ON_CHARGE, 30, packet) == null, "old energy quote");
                packet.setIndex(0, 9);
                packet.writeByte(1);
                require(page.request(BufferOffer.ON_CHARGE, 29, packet) == null, "extra energy field");
                packet.setIndex(0, 8);
                packet.writeByte(test == 2 ? 2 : 1);
                Selection chosen = page.request(BufferOffer.ON_CHARGE, 29, packet);
                require(chosen != null && chosen.orders == (test == 2 ? 2 : 1), "server-sized whole orders");
                require(
                    bender.setStoredEU(test == 0 ? 21503 : 21504) && mill.setStoredEU(test == 1 ? 19199 : 19200),
                    "start boundary");
                if (test == 3) north.setOwnerUuid(UUID.randomUUID());
                if (test == 4) east.setOwnerUuid(UUID.randomUUID());
                if (test == 5) personal.removeTag(FabricationPreset.KEY);
                if (test >= 3 && test <= 5) require(route.gatherPower(owner) == null, "withdraw gathering sample");
                boolean accepted = test >= 6;
                require(
                    route.confirm(chosen, true) == accepted && !route.confirm(chosen, true)
                        && route.gatherPower(owner) == null,
                    "spent or low collection " + test);
                require(
                    count(inlet, null) == (accepted ? 5 : 0)
                        && count(north, null) == (reverse ? 6 : 4) - (accepted ? chosen.count : 0)
                        && count(east, null) == (reverse ? 4 : 6) - (accepted ? chosen.extra : 0),
                    "exact paired debits " + test);
                north.setOwnerUuid(owner.getUniqueID());
                east.setOwnerUuid(owner.getUniqueID());
                personal.setTag(FabricationPreset.KEY, saved);
                FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
                require((receipt != null) == accepted, "guarded receipt only on success");
                if (!accepted) continue;
                FabricationPair receiver = FabricationPair.bind(owner, origin, inlet);
                receiver.transfer = receipt;
                FabricationPlan next = receiver.openingForTool();
                FabricationPreset proposal = receiver.preset(next);
                require(
                    proposal.guarded() && proposal.fromTransfer() && mill.setStoredEU(19199),
                    "lost one EU before loading");
                require(
                    !receiver.submit(
                        proposal.route(next)
                            .select(1, 3),
                        false,
                        false) && count(inlet, plates) == 2
                        && count(inlet, wires) == 3
                        && bender.getStoredEU() == 21504
                        && mill.getStoredEU() == 19199,
                    "ordinary loading still checks charge");
            }
        } finally {
            packet.release();
            north.setOwnerUuid(owner.getUniqueID());
            east.setOwnerUuid(owner.getUniqueID());
            personal.setTag(FabricationPreset.KEY, saved);
            bender.setStoredEU(bendEU);
            mill.setStoredEU(wireEU);
            inlet.setInventorySlotContents(0, first);
            inlet.setInventorySlotContents(1, second);
            north.setInventorySlotContents(0, plates.copy());
            east.setInventorySlotContents(0, wires.copy());
        }
        System.out
            .println("GTIE PASS: M1cr two buffers, charge at transfer and load, lost access, reversal and replay");
    }

    private void checkGatherSeries(ItemStack plates, ItemStack wires, NBTTagCompound personal) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        NBTTagCompound saved = personal.getCompoundTag(FabricationPreset.KEY);
        ItemStack first = ItemStack.copyItemStack(inlet.getStackInSlot(0));
        ItemStack second = ItemStack.copyItemStack(inlet.getStackInSlot(1));
        try {
            for (int test = 0; test < 9; test++) {
                boolean reverse = test == 8;
                ItemStack left = reverse ? wires : plates, right = reverse ? plates : wires;
                north.setInventorySlotContents(0, GTUtility.copyAmount(reverse ? 6 : 4, left));
                east.setInventorySlotContents(0, GTUtility.copyAmount(reverse ? 4 : 6, right));
                inlet.setInventorySlotContents(0, reverse ? GTUtility.copyAmount(1, plates) : null);
                inlet.setInventorySlotContents(1, reverse ? GTUtility.copyAmount(2, wires) : null);
                BufferRoute route = open();
                BufferOffer page = route.preview();
                checkPresetPacket(page);
                packet.clear();
                page.write(packet);
                require(packet.readableBytes() <= 16384, "bounded collection");
                BufferOffer copy = BufferOffer.read(packet, owner.dimension);
                require(
                    copy != null && copy.seriesLimit() == 2
                        && copy.series(3) == null
                        && copy.series(2).machine == (reverse ? 1 : 0)
                        && copy.series(2).count == 4
                        && copy.series(2).extra == (reverse ? 3 : 6),
                    "two debits in physical order " + test);
                packet.clear();
                packet.writeLong(43)
                    .writeByte(3);
                require(page.request(BufferOffer.SERIES, 43, packet) == null, "unavailable third order");
                packet.setIndex(0, 8);
                packet.writeByte(2);
                require(page.request(BufferOffer.SERIES, 44, packet) == null, "expired series");
                packet.readerIndex(0);
                Selection order = page.request(BufferOffer.SERIES, 43, packet);
                require(order != null && order.cycles(0) == 2 && order.cycles(1) == 6, "two whole orders");
                if (test == 0) north.setOwnerUuid(UUID.randomUUID());
                if (test == 1) east.setOwnerUuid(UUID.randomUUID());
                if (test == 2) north.setInventorySlotContents(0, GTUtility.copyAmount(3, plates));
                if (test == 3) east.setInventorySlotContents(0, GTUtility.copyAmount(5, wires));
                if (test == 4) inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
                if (test == 5) personal.removeTag(FabricationPreset.KEY);
                if (test == 6) {
                    bender.setOwnerUuid(UUID.randomUUID());
                    require(route.gatherPower(owner) == null, "receiver access lost");
                }
                int before = count(inlet, null), a = count(north, left), b = count(east, right);
                boolean ok = test >= 7;
                require(
                    route.confirm(order) == ok && !route.confirm(order) && !route.confirm(page.preset),
                    "one reviewed collection " + test);
                require(
                    count(inlet, null) == (ok ? 10 : before) && count(north, left) == a - (ok ? order.count : 0)
                        && count(east, right) == b - (ok ? order.extra : 0)
                        && bender.getStoredEU() == 0
                        && mill.getStoredEU() == 0,
                    "no partial collection or load " + test);
                north.setOwnerUuid(owner.getUniqueID());
                east.setOwnerUuid(owner.getUniqueID());
                bender.setOwnerUuid(owner.getUniqueID());
                personal.setTag(FabricationPreset.KEY, saved);
                FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
                require((receipt != null) == ok, "only a completed transfer proposes loading");
                if (ok) {
                    FabricationPair receiver = FabricationPair.bind(owner, origin, inlet);
                    receiver.transfer = receipt;
                    FabricationPlan next = receiver.openingForTool();
                    FabricationPreset proposal = receiver.preset(next);
                    require(
                        proposal.fromTransfer() && proposal.bend == 2
                            && proposal.wire == 6
                            && count(inlet, plates) == 4
                            && count(inlet, wires) == 6,
                        "separate load for two");
                    personal.removeTag(FabricationPreset.KEY);
                    require(
                        !receiver.confirm(
                            proposal.route(next)
                                .select(2, 6))
                            && count(inlet, null) == 10,
                        "saved pair removed before approval");
                    personal.setTag(FabricationPreset.KEY, saved);
                }
            }
        } finally {
            packet.release();
            inlet.setInventorySlotContents(0, first);
            inlet.setInventorySlotContents(1, second);
            north.setInventorySlotContents(0, plates.copy());
            east.setInventorySlotContents(0, wires.copy());
        }
        System.out.println("GTIE PASS: M1cp two buffers, 4+6, reversed credit, both owners, stale, preset and replay");
    }

    private void checkPreset() {
        ItemStack plates = north.getStackInSlot(0)
            .copy(),
            wires = east.getStackInSlot(0)
                .copy();
        NBTTagCompound root = owner.getEntityData();
        NBTTagCompound original = (NBTTagCompound) root.getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG)
            .copy();
        try {
            inlet.setInventorySlotContents(0, plates.copy());
            inlet.setInventorySlotContents(1, GTUtility.copyAmount(3, wires));
            FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
            require(
                pair.submit(
                    pair.preview()
                        .select(1, 3),
                    true),
                "save pair");
            checkGatherSeries(plates, wires, root.getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG));
            checkGatherPower(plates, wires, root.getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG));
            checkGatherStock(plates, wires, root.getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG));
            checkFragmented(plates, wires, root.getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG));
            checkLocalRefill(plates, wires, root.getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG));
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
            NBTTagCompound personal = root.getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG);
            NBTTagCompound saved = personal.getCompoundTag(FabricationPreset.KEY);
            BufferRoute route = open();
            Selection order = route.preview().preset;
            require(
                order != null && order.machine == 0 && order.count == 1 && order.extra == 2,
                "two saved shortfalls");
            checkPresetPacket(route.preview());
            BufferRoute stale = open();
            Selection outdated = stale.preview().preset;
            personal.removeTag(FabricationPreset.KEY);
            require(
                outdated != null && !stale.confirm(outdated)
                    && open().preview().preset == null
                    && count(north, plates) == 2
                    && count(east, wires) == 6
                    && count(inlet, null) == 2,
                "removed pair cancels both");
            personal.setTag(FabricationPreset.KEY, saved);
            require(
                route.confirm(order) && !route.confirm(order)
                    && count(north, plates) == 1
                    && count(east, wires) == 4
                    && count(inlet, plates) == 2
                    && count(inlet, wires) == 3,
                "one preset collection");
            FabricationPair receiver = FabricationPair.bind(owner, origin, inlet);
            receiver.transfer = FabricationUI.INSTANCE.takeTransfer(owner);
            FabricationPlan plan = receiver.openingPreview();
            require(
                receiver.preset(plan)
                    .fromTransfer() && FabricationUI.INSTANCE.takeTransfer(owner) == null,
                "single-use proposal");
            personal.removeTag(FabricationPreset.KEY);
            require(!receiver.confirm(plan.select(1, 3)) && count(inlet, null) == 5, "removed pair stops load");
            personal.setTag(FabricationPreset.KEY, saved);
            north.setInventorySlotContents(0, wires.copy());
            east.setInventorySlotContents(0, plates.copy());
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
            BufferRoute reverse = open();
            order = reverse.preview().preset;
            require(order != null && order.machine == 1 && order.count == 2 && order.extra == 1, "reversed preset");
            checkPresetPacket(reverse.preview());
            require(
                reverse.confirm(order) && count(north, wires) == 4
                    && count(east, plates) == 1
                    && count(inlet, plates) == 2
                    && count(inlet, wires) == 3
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "saved cycles stay with machines");
        } finally {
            root.setTag(EntityPlayerMP.PERSISTED_NBT_TAG, original);
            north.setInventorySlotContents(0, plates);
            east.setInventorySlotContents(0, wires);
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
        }
        require(intact(), "saved fixture restored");
        System.out
            .println("GTIE PASS: M1y saved pair 1+3, both orders, removed before collect/load, packet and replay");
    }

    private Selection pooledRequest(BufferOffer page, boolean saved) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            int size = buf.writerIndex();
            BufferOffer copy = BufferOffer.read(buf, owner.dimension);
            require(
                copy != null && copy.pool != null
                    && copy.pool.first.equals(page.pool.first)
                    && copy.pool.second.equals(page.pool.second)
                    && copy.pool.a.same(page.pool.a)
                    && copy.pool.b.same(page.pool.b)
                    && copy.held()
                        .same(page.held())
                    && (copy.preset != null) == saved,
                "joint source quote");
            // Target and flag, two addresses, two physical rows, recipes and assignment.
            int second = 14 + 2 * 12 + 11;
            for (int index : new int[] { 13, second, second + 2, second + 3, second + 4, size - 1 }) {
                int old = buf.getUnsignedByte(index);
                buf.setByte(index, index == second + 4 || index == size - 1 && saved ? 0 : 255);
                buf.readerIndex(0);
                require(BufferOffer.read(buf, owner.dimension) == null, "bad pooled packet " + index);
                buf.setByte(index, old);
            }
            buf.setIndex(0, size - 1);
            require(BufferOffer.read(buf, owner.dimension) == null, "truncated pool");
            buf.clear();
            buf.writeLong(85);
            if (saved) {
                require(
                    copy.preset.cycles(0) == 1 && copy.preset.cycles(1) == 3 && copy.preset.total() == 3,
                    "saved aggregate");
                return page.request(9, 85, buf);
            }
            buf.writeByte(0)
                .writeByte(1)
                .writeByte(10)
                .writeByte(1);
            for (int id : new int[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 11 }) {
                buf.readerIndex(0);
                require(page.request(id, 85, buf) == null, "no direct debit from logical quote");
            }
            buf.readerIndex(0);
            require(page.request(10, 84, buf) == null, "stale revision");
            for (int i = 8; i < 12; i++) {
                int old = buf.getUnsignedByte(i);
                buf.setByte(i, 255);
                buf.readerIndex(0);
                require(page.request(10, 85, buf) == null, "invalid pooled request");
                buf.setByte(i, old);
            }
            buf.readerIndex(0);
            return page.request(10, 85, buf);
        } finally {
            buf.release();
        }
    }

    private void checkPool() {
        ItemStack plates = north.getStackInSlot(0)
            .copy(),
            wires = east.getStackInSlot(0)
                .copy();
        NBTTagCompound personal = owner.getEntityData()
            .getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG);
        NBTTagCompound original = (NBTTagCompound) personal.copy();
        try {
            personal.removeTag(FabricationPreset.KEY);
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            east.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            inlet.setInventorySlotContents(0, plates.copy());
            BufferRoute route = openPool();
            Selection request = pooledRequest(route.preview(), false);
            require(request != null && request.total() == 3 && request.cycles(1) == 3, "two + one round to twelve");
            for (IInventory inv : new IInventory[] { north, east, inlet }) {
                BufferRoute stale = openPool();
                Selection choice = manualPool(stale);
                ItemStack stack = inv.getStackInSlot(0);
                stack.stackSize--;
                require(!stale.confirm(choice), "changed physical stock");
                stack.stackSize++;
            }
            BufferRoute denied = openPool();
            Selection choice = manualPool(denied);
            east.setOwnerUuid(UUID.randomUUID());
            try {
                require(!denied.confirm(choice), "revoked second owner");
            } finally {
                east.setOwnerUuid(owner.getUniqueID());
            }
            require(
                count(north, wires) == 2 && count(east, wires) == 2
                    && count(inlet, plates) == 2
                    && count(inlet, wires) == 0
                    && FabricationUI.INSTANCE.takeTransfer(owner) == null,
                "no partial pooled transfer");
            require(
                route.confirm(request) && !route.confirm(request)
                    && count(north, null) == 0
                    && count(east, wires) == 1
                    && count(inlet, wires) == 3
                    && count(inlet, plates) == 2,
                "single pooled deposit");
            FabricationPair receiver = FabricationPair.bind(owner, origin, inlet);
            receiver.transfer = FabricationUI.INSTANCE.takeTransfer(owner);
            FabricationPlan plan = receiver.openingPreview()
                .goalRoute();
            require(
                plan != null && plan.target(0) == 1
                    && plan.target(1) == 10
                    && FabricationUI.INSTANCE.takeTransfer(owner) == null,
                "rounded goals survive pooled supply");
            FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
            require(
                pair.submit(
                    pair.preview()
                        .select(1, 3),
                    true),
                "save pooled pair");
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            east.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            inlet.setInventorySlotContents(1, null);
            BufferRoute saved = openPool();
            Selection order = pooledRequest(saved.preview(), true);
            require(
                order != null && saved.confirm(order)
                    && count(inlet, wires) == 3
                    && count(north, null) == 0
                    && count(east, wires) == 1
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "saved pair from both lots");
            personal.removeTag(FabricationPreset.KEY);
            // Existing stock reduces the total once. The second lot is checked but never rewritten.
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
            BufferRoute partial = openPool();
            ItemStack untouched = east.getStackInSlot(0);
            require(
                partial.confirm(manualPool(partial)) && count(north, null) == 0
                    && east.getStackInSlot(0) == untouched
                    && count(inlet, wires) == 3
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "subtract inlet once");
            // Reverse the lanes. A single plate cannot run the Bender at setting 2.
            north.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            east.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            inlet.setInventorySlotContents(0, null);
            BufferRoute reverse = openPool();
            BufferOffer page = reverse.preview();
            require(
                reverse.confirm(Selection.supply(page.rows.get(0), 0, 1, page.held(), 10)) && count(north, null) == 0
                    && count(east, null) == 0
                    && count(inlet, plates) == 2
                    && count(inlet, wires) == 3
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "one plate per source");
        } finally {
            owner.getEntityData()
                .setTag(EntityPlayerMP.PERSISTED_NBT_TAG, original);
            north.setInventorySlotContents(0, plates);
            east.setInventorySlotContents(0, wires);
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
        }
        require(intact(), "pool fixture restored");
        System.out
            .println("GTIE PASS: M1z combined 2+1, preset, partial, reverse 1+1, stale, denied, packet and replay");
    }

    private BufferRoute openPool() {
        BufferRoute route = BufferRoute.gather(owner, origin, inlet);
        require(route != null && route.preview() != null && route.preview().pool != null, "pooled source page");
        return route;
    }

    private Selection manualPool(BufferRoute route) {
        BufferOffer page = route.preview();
        return Selection.supply(page.rows.get(0), 1, 10, page.held(), 1);
    }

    private Selection sharedRequest(BufferOffer page, boolean saved) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int size = packet.writerIndex();
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            require(
                copy != null && copy.sharedPool()
                    && copy.pool.a.same(page.pool.a)
                    && copy.pool.b.same(page.pool.b)
                    && copy.held() == null
                    && (copy.preset != null) == saved,
                "shared pool round trip");
            Selection shown = Selection.shared(copy.rows.get(0), 3, 10);
            require(
                copy.accepts(shown) && shown.count == 3 && shown.cycles(0) == 2 && shown.cycles(1) == 3,
                "existing wire counted once");
            packet.setIndex(0, size - 1);
            require(BufferOffer.read(packet, owner.dimension) == null, "short shared pool");
            packet.setIndex(0, size);
            packet.setByte(13, 244);
            require(BufferOffer.read(packet, owner.dimension) == null, "no held credit in shared quote");
            packet.clear();
            packet.writeLong(93);
            if (saved) {
                require(
                    copy.preset.shared() && copy.preset.count == 3
                        && copy.preset.wanted == 4
                        && copy.preset.otherWanted == 12,
                    "shared preset yields");
                return page.request(9, 93, packet);
            }
            packet.writeByte(0)
                .writeByte(3)
                .writeByte(10);
            for (int id : new int[] { 1, 5, 6, 7, 9, 10, 11 }) {
                packet.readerIndex(0);
                require(page.request(id, 93, packet) == null, "shared operation only");
            }
            packet.readerIndex(0);
            require(page.request(8, 94, packet) == null, "wrong revision");
            packet.setByte(10, 20);
            packet.readerIndex(0);
            require(page.request(8, 93, packet) == null, "combined goals over stock");
            packet.setByte(10, 10);
            packet.readerIndex(0);
            return page.request(8, 93, packet);
        } finally {
            packet.release();
        }
    }

    private void checkGuardedDeposit(ItemStack wires, ItemStack plates, NBTTagCompound personal, PacketBuffer buf) {
        ItemStack[] bag = owner.inventory.mainInventory, original = bag.clone();
        long bendEU = bender.getStoredEU(), wireEU = mill.getStoredEU();
        NBTTagCompound saved = personal.getCompoundTag(FabricationPreset.KEY);
        boolean shared = plates == null;
        int threshold = shared ? 7296 : 21504;
        try {
            for (int i = 0; i < bag.length; i++) if (i != owner.inventory.currentItem) bag[i] = null;
            for (int test = 0; test < 8; test++) {
                inlet.setInventorySlotContents(0, null);
                inlet.setInventorySlotContents(1, null);
                inlet.setInventorySlotContents(7, null);
                require(count(inlet, null) == 0, "empty guarded fixture " + test);
                bag[9] = GTUtility.copyAmount(shared ? 15 : 9, wires);
                bag[10] = shared ? null : GTUtility.copyAmount(6, plates);
                require(bender.setStoredEU(CHARGE) && mill.setStoredEU(CHARGE), "charge both");
                FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
                require(pair.openingForTool() == null && pair.canViewMaterials(owner), "direct energy offer");
                MaterialList list = pair.materials();
                buf.clear();
                list.write(buf);
                MaterialList copy = MaterialList.read(buf, owner.dimension);
                BatchPower.Sample charge = pair.power(owner);
                require(
                    copy != null && copy.batchLimit == 3 && charge != null && charge.batches(copy) == 1,
                    "one powered pair of three");
                require(
                    bender.setStoredEU(test == 0 ? threshold - 1 : threshold)
                        && mill.setStoredEU(test == 1 ? 19199 : 19200),
                    "exact or short");
                if (test == 2) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 3) personal.removeTag(FabricationPreset.KEY);
                if (test == 4) bag[9].stackSize--;
                charge = pair.power(owner);
                if (test == 2 || test == 3) require(charge == null, "withdraw lost access or preset");
                else require(charge != null && charge.batches(copy) == (test < 2 ? 0 : 1), "whole charge only");
                int before = count(owner.inventory, wires);
                boolean accepted = test >= 6;
                require(
                    pair.deposit(list, test == 5 ? 2 : 1, true) == accepted && !pair.deposit(list),
                    "guarded transfer recheck and replay " + test);
                bender.setOwnerUuid(owner.getUniqueID());
                personal.setTag(FabricationPreset.KEY, saved);
                int moved = accepted ? 5 : 0;
                require(
                    count(inlet, null) == moved
                        && count(owner.inventory, wires) == before - (accepted ? shared ? 5 : 3 : 0)
                        && (shared || count(owner.inventory, plates) == (accepted ? 4 : 6)),
                    "guarded balances " + test);
                FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
                require((receipt != null) == accepted, "guarded hint");
                if (!accepted) continue;
                FabricationPair next = FabricationPair.bind(owner, origin, inlet);
                next.transfer = receipt;
                FabricationPlan page = next.openingForTool();
                FabricationPreset preset = next.preset(page);
                buf.clear();
                preset.write(buf);
                page.write(buf);
                FabricationPreset hint = FabricationPreset.read(buf);
                require(
                    hint != null && hint.guarded()
                        && hint.fromTransfer()
                        && hint.validFor(FabricationPlan.read(buf, owner.dimension)),
                    "guarded receipt round trip");
                FabricationPlan load = preset.route(page)
                    .select(preset.bend, preset.wire);
                require(mill.setStoredEU(19199), "lost charge after transfer");
                require(
                    !next.submit(load, false, test == 7) && count(inlet, null) == 5
                        && bender.getStoredEU() == threshold
                        && mill.getStoredEU() == 19199,
                    "keep staged goods even on ordinary approval");
            }
        } finally {
            System.arraycopy(original, 0, bag, 0, bag.length);
            bender.setOwnerUuid(owner.getUniqueID());
            bender.setStoredEU(bendEU);
            mill.setStoredEU(wireEU);
            personal.setTag(FabricationPreset.KEY, saved);
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
            inlet.setInventorySlotContents(7, null);
        }
        System.out.println("GTIE PASS: M1cd guarded inlet, shared=" + shared + ", both approvals recheck EU");
    }

    private void checkExtension(ItemStack wires, boolean shared, PacketBuffer buf) {
        // 7 wires cover one shared 2+3 pair, or two distinct 1+3 pairs with four steel plates.
        int first = shared ? 2 : 3;
        for (int attempt = 0; attempt < 3; attempt++) {
            FabricationPair side = FabricationPair.bind(owner, origin, inlet);
            require(side.openingForTool() != null && side.materials() == null, "keep funded lid editor");
            side.preferRefill = true;
            require(side.openingForTool() == null && side.canViewMaterials(owner), "funded side quote");
            MaterialList list = side.materials();
            buf.clear();
            list.write(buf);
            MaterialList copy = MaterialList.read(buf, owner.dimension);
            require(
                copy != null && copy.firstDeposit() == first
                    && copy.batches(first - 1) == null
                    && copy.batches(3)
                        .transferCount() == (shared ? 8 : 4),
                "only offer additional inputs");
            buf.readerIndex(0);
            buf.setByte(buf.writerIndex() - 7, first - 1);
            require(MaterialList.read(buf, owner.dimension) == null, "no empty range");
            int held = count(owner.inventory, wires);
            if (attempt == 1) inlet.getStackInSlot(shared ? 7 : 0).stackSize++;
            require(
                side.deposit(list, attempt == 0 ? first - 1 : 3) == (attempt == 2) && !side.deposit(list, 3),
                "no empty, stale or replayed extensions");
            if (attempt == 1) inlet.getStackInSlot(shared ? 7 : 0).stackSize--;
            int amount = attempt == 2 ? shared ? 8 : 2 : 0;
            require(
                count(inlet, wires) == 7 + amount && count(owner.inventory, wires) == held - amount,
                "extension credits");
            FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
            require((receipt != null) == (attempt == 2), "only after refill");
            if (receipt != null) {
                FabricationPair next = FabricationPair.bind(owner, origin, inlet);
                next.transfer = receipt;
                FabricationPlan page = next.openingForTool();
                FabricationPreset preset = next.preset(page);
                require(
                    preset.fromTransfer() && preset.validFor(page)
                        && preset.bend == (shared ? 6 : 3)
                        && preset.wire == 9,
                    "extended review");
            }
        }
        System.out.println("GTIE PASS: M1cc funded chest, shared=" + shared + ", exact extension and recheck");
    }

    private void checkSharedInlet(ItemStack wires, NBTTagCompound personal) {
        ItemStack[] bag = owner.inventory.mainInventory, original = bag.clone();
        NBTTagCompound saved = (NBTTagCompound) personal.getCompoundTag(FabricationPreset.KEY)
            .copy();
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int i = 0; i < bag.length; i++) if (i != owner.inventory.currentItem) bag[i] = null;
            inlet.setInventorySlotContents(0, null);
            checkGuardedDeposit(wires, null, personal, buf);
            for (int test = 0; test <= 7; test++) {
                int held = test == 6 ? 0 : 2;
                inlet.setInventorySlotContents(7, held == 0 ? null : GTUtility.copyAmount(held, wires));
                bag[9] = GTUtility.copyAmount(1, wires);
                bag[10] = GTUtility.copyAmount(test == 0 ? 1 : 31, wires);
                FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
                if (test == 0) require(
                    pair.openingForTool()
                        .shared(),
                    "keep manual split on lid");
                pair.preferRefill = true;
                require(pair.openingForTool() == null && pair.canViewMaterials(owner), "shared direct refill");
                MaterialList list = pair.materials();
                buf.clear();
                list.write(buf);
                MaterialList copy = MaterialList.read(buf, owner.dimension);
                require(
                    copy != null && copy.shared()
                        && copy.deposit == (test != 0)
                        && copy.batchLimit == (test == 0 ? 1 : 5)
                        && copy.transferCount() == 5 - held
                        && copy.toDeposit(1) == 0
                        && copy.coverage() == (test == 0 ? 0 : 6)
                        && copy.shortage(0, 1) == (test == 0 ? 1 : 0)
                        && copy.shortage(1, 1) == 0,
                    "one balance for both lanes");
                for (int offset : new int[] { 8, 2 }) {
                    buf.readerIndex(0);
                    buf.setByte(buf.writerIndex() - offset, 1);
                    require(MaterialList.read(buf, owner.dimension) == null, "reject doubled shared credit");
                    buf.setByte(buf.writerIndex() - offset, 0);
                }
                if (test == 1) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                if (test == 2) inlet.getStackInSlot(7).stackSize++;
                if (test == 3) bag[10].stackSize--;
                if (test == 4) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 5) personal.removeTag(FabricationPreset.KEY);
                int prior = count(inlet, wires), pocket = count(owner.inventory, wires);
                int multiple = test == 7 ? 5 : 1;
                boolean accept = test >= 6;
                require(pair.deposit(list, multiple) == accept && !pair.deposit(list), "shared recheck and replay");
                int moved = accept ? 5 * multiple - held : 0;
                require(
                    count(inlet, wires) == prior + moved && count(owner.inventory, wires) == pocket - moved,
                    "no lost or extra wires");
                bender.setOwnerUuid(owner.getUniqueID());
                if (test == 5) personal.setTag(FabricationPreset.KEY, saved.copy());
                FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
                require((receipt != null) == accept, "shared receipt");
                if (test == 1) inlet.setInventorySlotContents(0, null);
                if (!accept) continue;
                FabricationPair next = FabricationPair.bind(owner, origin, inlet);
                next.transfer = receipt;
                FabricationPlan page = next.openingForTool();
                FabricationPreset review = next.preset(page);
                buf.clear();
                review.write(buf);
                page.write(buf);
                FabricationPreset hint = FabricationPreset.read(buf);
                FabricationPlan displayed = FabricationPlan.read(buf, owner.dimension);
                require(
                    hint != null && hint.validFor(displayed)
                        && hint.fromTransfer()
                        && hint.bend == 2 * multiple
                        && hint.wire == 3 * multiple
                        && displayed.slot(0) == (held == 0 ? 0 : 7)
                        && saved.equals(personal.getCompoundTag(FabricationPreset.KEY)),
                    "separate approval with original preset intact");
                FabricationPlan load = page.select(hint.bend, hint.wire);
                personal.removeTag(FabricationPreset.KEY);
                require(!next.confirm(load) && count(inlet, wires) == 5 * multiple, "revoked shared load");
                personal.setTag(FabricationPreset.KEY, saved.copy());
                inlet.setInventorySlotContents(0, null);
            }
            inlet.setInventorySlotContents(7, GTUtility.copyAmount(7, wires));
            checkExtension(wires, true, buf);
        } finally {
            buf.release();
            bender.setOwnerUuid(owner.getUniqueID());
            System.arraycopy(original, 0, bag, 0, bag.length);
            inlet.setInventorySlotContents(7, null);
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(5, wires));
            personal.setTag(FabricationPreset.KEY, saved);
        }
        System.out.println("GTIE PASS: M1cb shared direct feed, stale stacks, ownership, packet, preset and replay");
    }

    private void checkSharedPool() {
        ItemStack plates = north.getStackInSlot(0)
            .copy(),
            wires = east.getStackInSlot(0)
                .copy();
        NBTTagCompound personal = owner.getEntityData()
            .getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG);
        NBTTagCompound original = (NBTTagCompound) personal.copy();
        MTEBasicMachine machine = (MTEBasicMachine) bender.getMetaTileEntity();
        int slot = machine.getCircuitSlot();
        ItemStack selector = machine.getStackInSlot(slot)
            .copy();
        try {
            personal.removeTag(FabricationPreset.KEY);
            machine.setInventorySlotContents(slot, GTUtility.getIntegratedCircuit(1));
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            east.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            BufferRoute route = openPool();
            Selection order = sharedRequest(route.preview(), false);
            require(order != null && order.count == 3, "shared shortfall");
            for (int test = 0; test < 3; test++) {
                BufferRoute stale = openPool();
                Selection choice = Selection.shared(stale.preview().rows.get(0), 3, 10);
                if (test == 0) machine.setInventorySlotContents(slot, selector.copy());
                if (test == 1) inlet.getStackInSlot(0).stackSize++;
                if (test == 2) east.getStackInSlot(0).stackSize--;
                require(!stale.confirm(choice), "changed shared quote");
                machine.setInventorySlotContents(slot, GTUtility.getIntegratedCircuit(1));
                if (test == 1) inlet.getStackInSlot(0).stackSize--;
                if (test == 2) east.getStackInSlot(0).stackSize++;
            }
            require(
                count(north, wires) == 2 && count(east, wires) == 2 && count(inlet, wires) == 2,
                "unchanged shared balances");
            require(
                route.confirm(order) && !route.confirm(order)
                    && count(north, null) == 0
                    && count(east, wires) == 1
                    && count(inlet, wires) == 5,
                "one shared credit");
            FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
            pair.transfer = FabricationUI.INSTANCE.takeTransfer(owner);
            FabricationPlan goal = pair.openingPreview();
            require(
                goal.shared() && goal.target(0) == 3
                    && goal.target(1) == 10
                    && goal.select(2, 3)
                        .inputs() == 5,
                "shared goals carried");
            require(pair.submit(goal.select(2, 3), true), "save shared pair");
            checkSharedInlet(wires, personal);
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            east.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            BufferRoute saved = openPool();
            require(
                saved.confirm(sharedRequest(saved.preview(), true)) && count(north, null) == 0
                    && count(east, wires) == 1
                    && count(inlet, wires) == 5
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "pooled shared preset");
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            require(openPool().preview().preset == null, "no transfer for covered preset");
        } finally {
            machine.setInventorySlotContents(slot, selector);
            owner.getEntityData()
                .setTag(EntityPlayerMP.PERSISTED_NBT_TAG, original);
            north.setInventorySlotContents(0, plates);
            east.setInventorySlotContents(0, wires);
            inlet.setInventorySlotContents(0, null);
        }
        require(intact(), "shared pool restored");
        System.out.println(
            "GTIE PASS: M1aa one stock for both lanes, 2 held + 3 delivered, preset, stale, packet and replay");
    }

    private Selection mixedRequest(BufferOffer page, int index, int machine, int firstGoal, int secondGoal) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int size = packet.writerIndex();
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            require(
                size < 16384 && copy != null
                    && copy.gathering() == page.gathering()
                    && (!copy.gathering() || copy.suggested() != null)
                    && copy.combinations.size() == page.combinations.size(),
                "mixed quote");
            packet.setIndex(0, size - 1);
            require(BufferOffer.read(packet, owner.dimension) == null, "truncated mixed quote");
            packet.clear();
            BufferOffer option = copy.combinations.get(index);
            if (!page.gathering()) {
                BufferOffer.Pool pool = page.combinations.get(index).pool;
                require(
                    option.pool.local() && option.pool.first.equals(pool.first)
                        && option.pool.lots.size() == pool.lots.size(),
                    "local pool shape");
                for (int i = 0; i < pool.lots.size(); i++) require(
                    pool.lots.get(i)
                        .same(option.pool.lots.get(i)),
                    "local slot identity");
            }
            Selection order = machine < 0 ? option.preset
                : option.pairedLots()
                    ? Selection.supply(option.rows.get(0), machine, firstGoal, option.rows.get(1), secondGoal)
                    : option.sharedPool() ? Selection.shared(option.rows.get(0), firstGoal, secondGoal)
                        : Selection.supply(option.rows.get(0), machine, firstGoal, option.held(), secondGoal);
            require(order != null && option.accepts(order) && copy.quoteFor(order) == option, "selected quote");
            copy.writeCombination(packet, 87, order);
            int action = packet.getUnsignedByte(1);
            if (option.pairedLots() && machine >= 0) {
                require(action == 7 && packet.writerIndex() == 15, "two groups by output");
                for (int offset : new int[] { 10, 11, 12, 13, 14 }) {
                    int previous = packet.getUnsignedByte(offset);
                    packet.setByte(offset, offset == 13 ? 0 : 255);
                    packet.readerIndex(0);
                    require(page.request(BufferOffer.COMBINE, 87, packet) == null, "forged group, lane or target");
                    packet.setByte(offset, previous);
                }
                packet.readerIndex(0);
            }
            require(page.request(BufferOffer.COMBINE, 86, packet) == null, "mixed revision");
            packet.readerIndex(0);
            packet.setByte(0, copy.combinations.size());
            require(page.request(BufferOffer.COMBINE, 87, packet) == null, "unknown combination");
            packet.readerIndex(0);
            packet.setByte(0, index);
            packet.setByte(1, 5);
            require(page.request(BufferOffer.COMBINE, 87, packet) == null, "mixed raw transfer");
            packet.readerIndex(0);
            packet.setByte(1, action);
            packet.writeByte(0);
            require(page.request(BufferOffer.COMBINE, 87, packet) == null, "trailing mixed request");
            packet.setIndex(0, packet.writerIndex() - 1);
            Selection result = page.request(BufferOffer.COMBINE, 87, packet);
            require(result != null && page.quoteFor(result) == page.combinations.get(index), "server selected quote");
            return result;
        } finally {
            packet.release();
        }
    }

    private BufferRoute oneBuffer() {
        BufferRoute route = BufferRoute.bind(owner, new Pos(owner.dimension, origin.x, origin.y, origin.z - 1), north);
        require(
            route != null && route.preview() != null
                && route.preview().branch == null
                && route.preview().combinations.size() == 1,
            "one local group");
        return route;
    }

    private BufferRoute localPair() {
        BufferRoute route = BufferRoute.bind(owner, new Pos(owner.dimension, origin.x, origin.y, origin.z - 1), north);
        require(
            route != null && route.preview() != null
                && !route.preview().combinations.isEmpty()
                && route.preview().combinations.get(0)
                    .pairedLots(),
            "paired groups from one buffer");
        return route;
    }

    private void checkLocalPair() {
        ItemStack plates = north.getStackInSlot(0)
            .copy(),
            wires = east.getStackInSlot(0)
                .copy();
        NBTTagCompound personal = owner.getEntityData()
            .getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG);
        NBTTagCompound original = (NBTTagCompound) personal.copy();
        try {
            personal.removeTag(FabricationPreset.KEY);
            east.setInventorySlotContents(0, null);
            // The Wiremill ingredient comes first physically. The approved chest order is Bender first.
            for (int i = 0; i < 4; i++) {
                north.setInventorySlotContents(
                    i,
                    (i & 1) == 0 ? GTUtility.copyAmount(2, wires) : GTUtility.copyAmount(1, plates));
            }
            ItemStack spare = new ItemStack(net.minecraft.init.Items.stick, 2);
            north.setInventorySlotContents(4, spare);
            for (int i : new int[] { 1, 2 }) {
                BufferRoute stale = localPair();
                Selection choice = mixedRequest(stale.preview(), 0, 0, 1, 10);
                ItemStack stack = north.getStackInSlot(i);
                north.setInventorySlotContents(i, null);
                require(!stale.confirm(choice), "changed ingredient");
                north.setInventorySlotContents(i, stack);
            }
            BufferRoute filled = localPair();
            Selection empty = mixedRequest(filled.preview(), 0, 0, 1, 10);
            inlet.setInventorySlotContents(1, spare.copy());
            require(!filled.confirm(empty) && count(inlet, null) == 2, "inlet no longer empty");
            inlet.setInventorySlotContents(1, null);
            BufferRoute denied = localPair();
            Selection request = mixedRequest(denied.preview(), 0, 0, 1, 10);
            north.setOwnerUuid(UUID.randomUUID());
            try {
                require(!denied.confirm(request), "paired access revoked");
            } finally {
                north.setOwnerUuid(owner.getUniqueID());
            }
            require(
                count(north, wires) == 4 && count(north, plates) == 2
                    && count(inlet, null) == 0
                    && FabricationUI.INSTANCE.takeTransfer(owner) == null,
                "rejections preserve both groups");

            BufferRoute route = localPair();
            Selection order = mixedRequest(route.preview(), 0, 0, 1, 10);
            Selection individual = new Selection(route.preview().rows.get(0), 1);
            require(
                order.count == 2 && order.extra == 3
                    && route.confirm(order)
                    && !route.confirm(order)
                    && route.preview() == null
                    && !route.confirm(individual)
                    && count(north, wires) == 1
                    && north.getStackInSlot(2).stackSize == 1
                    && count(north, plates) == 0
                    && north.getStackInSlot(4) == spare
                    && count(inlet, plates) == 2
                    && count(inlet, wires) == 3
                    && bender.getStoredEU() == 0
                    && mill.getStoredEU() == 0
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "both debits exactly once");

            FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
            require(
                pair.submit(
                    pair.preview()
                        .select(1, 3),
                    true),
                "save paired lots");
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            north.setInventorySlotContents(1, plates.copy());
            BufferRoute removed = localPair();
            Selection saved = mixedRequest(removed.preview(), 0, -1, 0, 0);
            personal.removeTag(FabricationPreset.KEY);
            require(
                !removed.confirm(saved) && count(north, plates) == 2
                    && count(north, wires) == 3
                    && count(inlet, null) == 0
                    && FabricationUI.INSTANCE.takeTransfer(owner) == null,
                "paired preset removed");
            BufferRoute single = localPair();
            require(
                single.confirm(mixedRequest(single.preview(), 0, 0, 1, 12)) && count(north, null) == 2
                    && north.getStackInSlot(4) == spare
                    && count(inlet, plates) == 2
                    && count(inlet, wires) == 3
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "one unsplit partner");
        } finally {
            owner.getEntityData()
                .setTag(EntityPlayerMP.PERSISTED_NBT_TAG, original);
            north.setInventorySlotContents(0, plates);
            east.setInventorySlotContents(0, wires);
            for (int i = 1; i <= 4; i++) north.setInventorySlotContents(i, null);
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
        }
        require(intact(), "paired fixture restored");
        System.out.println(
            "GTIE PASS: M1ad two materials, reverse order, split and single, stale, rights, preset, packet, replay");
    }

    private void checkLocalLots() {
        ItemStack plates = north.getStackInSlot(0)
            .copy(),
            wires = east.getStackInSlot(0)
                .copy();
        NBTTagCompound personal = owner.getEntityData()
            .getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG);
        NBTTagCompound original = (NBTTagCompound) personal.copy();
        try {
            personal.removeTag(FabricationPreset.KEY);
            ItemStack two = GTUtility.copyAmount(2, wires);
            east.setInventorySlotContents(0, null);
            north.setInventorySlotContents(0, two.copy());
            north.setInventorySlotContents(1, plates.copy());
            north.setInventorySlotContents(2, two.copy());
            inlet.setInventorySlotContents(0, plates.copy());
            ItemStack spare = north.getStackInSlot(1);
            BufferRoute denied = oneBuffer();
            Selection request = mixedRequest(denied.preview(), 0, 1, 10, 1);
            north.setOwnerUuid(UUID.randomUUID());
            try {
                require(!denied.confirm(request), "local extraction revoked");
            } finally {
                north.setOwnerUuid(owner.getUniqueID());
            }
            for (int slot : new int[] { 0, 2 }) {
                BufferRoute stale = oneBuffer();
                Selection prior = mixedRequest(stale.preview(), 0, 1, 10, 1);
                north.getStackInSlot(slot).stackSize--;
                require(!stale.confirm(prior), "changed local slot");
                north.getStackInSlot(slot).stackSize++;
            }
            BufferRoute changed = oneBuffer();
            Selection initial = mixedRequest(changed.preview(), 0, 1, 10, 1);
            inlet.getStackInSlot(0).stackSize--;
            require(!changed.confirm(initial), "changed held plates");
            inlet.getStackInSlot(0).stackSize++;
            require(
                count(inlet, null) == 2 && count(north, wires) == 4
                    && north.getStackInSlot(1) == spare
                    && FabricationUI.INSTANCE.takeTransfer(owner) == null,
                "rejected local orders are atomic");
            BufferRoute route = oneBuffer();
            Selection order = mixedRequest(route.preview(), 0, 1, 10, 1);
            Selection direct = new Selection(route.preview().rows.get(0), 1);
            require(
                route.confirm(order) && !route.confirm(order)
                    && !route.confirm(direct)
                    && count(inlet, wires) == 3
                    && count(inlet, plates) == 2
                    && north.getStackInSlot(0) == null
                    && north.getStackInSlot(1) == spare
                    && north.getStackInSlot(2).stackSize == 1
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "local 2+1 once");
            FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
            require(
                pair.submit(
                    pair.preview()
                        .select(1, 3),
                    true),
                "save local pair");
            inlet.setInventorySlotContents(1, null);
            north.setInventorySlotContents(0, two.copy());
            north.setInventorySlotContents(2, two.copy());
            BufferRoute removed = oneBuffer();
            Selection preset = mixedRequest(removed.preview(), 0, -1, 0, 0);
            personal.removeTag(FabricationPreset.KEY);
            require(
                !removed.confirm(preset) && count(north, wires) == 4 && count(inlet, null) == 2,
                "removed local preset");

            // A change at the very end of the source must cancel the entire approval, even with earlier slots intact.
            for (int i = 0; i < BufferOffer.SLOTS; i++)
                if (i != 1) north.setInventorySlotContents(i, GTUtility.copyAmount(1, wires));
            BufferRoute many = oneBuffer();
            BufferOffer group = many.preview().combinations.get(0);
            require(
                group.pool.lots.size() == 26 && group.pool.debit(2, 3) == 1 && group.pool.debit(3, 3) == 0,
                "paged debits");
            Selection large = mixedRequest(many.preview(), 0, 1, 10, 1);
            north.setInventorySlotContents(26, null);
            require(!many.confirm(large) && count(inlet, null) == 2 && count(north, wires) == 25, "last slot stale");
            BufferRoute normal = oneBuffer();
            Selection alternate = mixedRequest(normal.preview(), 0, 1, 10, 1);
            require(
                normal.confirm(new Selection(normal.preview().rows.get(0), 1)) && !normal.confirm(alternate)
                    && count(inlet, wires) == 1
                    && count(north, wires) == 24
                    && north.getStackInSlot(1) == spare
                    && FabricationUI.INSTANCE.takeTransfer(owner) == null,
                "individual slot mode");
        } finally {
            owner.getEntityData()
                .setTag(EntityPlayerMP.PERSISTED_NBT_TAG, original);
            north.setInventorySlotContents(0, plates);
            east.setInventorySlotContents(0, wires);
            for (int i = 1; i < BufferOffer.SLOTS; i++) north.setInventorySlotContents(i, null);
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
        }
        require(intact(), "local fixture restored");
        System.out.println(
            "GTIE PASS: M1ac one buffer 2+1, 26 slots, unselected stack, stale, revoked, removed preset, packet, replay");
    }

    private void checkMixed() {
        ItemStack plates = north.getStackInSlot(0)
            .copy(),
            wires = east.getStackInSlot(0)
                .copy();
        NBTTagCompound personal = owner.getEntityData()
            .getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG);
        NBTTagCompound original = (NBTTagCompound) personal.copy();
        MTEBasicMachine machine = (MTEBasicMachine) bender.getMetaTileEntity();
        int slot = machine.getCircuitSlot();
        ItemStack selector = machine.getStackInSlot(slot)
            .copy();
        try {
            personal.removeTag(FabricationPreset.KEY);
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            north.setInventorySlotContents(1, plates.copy());
            east.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            inlet.setInventorySlotContents(0, plates.copy());
            ItemStack spare = north.getStackInSlot(1);
            BufferRoute denied = open();
            Selection request = mixedRequest(denied.preview(), 0, 1, 10, 1);
            east.setOwnerUuid(UUID.randomUUID());
            try {
                require(!denied.confirm(request), "mixed revocation");
            } finally {
                east.setOwnerUuid(owner.getUniqueID());
            }
            for (IInventory source : new IInventory[] { north, east, inlet }) {
                BufferRoute stale = open();
                Selection choice = mixedRequest(stale.preview(), 0, 1, 10, 1);
                source.getStackInSlot(0).stackSize--;
                require(!stale.confirm(choice), "mixed stale stack");
                source.getStackInSlot(0).stackSize++;
            }
            require(
                count(north, wires) == 2 && count(east, wires) == 2
                    && count(inlet, null) == 2
                    && FabricationUI.INSTANCE.takeTransfer(owner) == null,
                "mixed denial atomic");
            BufferRoute route = open();
            Selection ordinary = route.preview()
                .suggested();
            require(
                route.confirm(mixedRequest(route.preview(), 0, 1, 10, 1)) && !route.confirm(ordinary)
                    && north.getStackInSlot(1) == spare
                    && count(east, wires) == 1
                    && count(inlet, wires) == 3
                    && count(inlet, plates) == 2
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "mixed pool once");
            FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
            require(
                pair.submit(
                    pair.preview()
                        .select(1, 3),
                    true),
                "save mixed pair");
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            east.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            inlet.setInventorySlotContents(1, null);
            BufferRoute preset = open();
            Selection saved = mixedRequest(preset.preview(), 0, -1, 0, 0);
            personal.removeTag(FabricationPreset.KEY);
            require(!preset.confirm(saved) && count(inlet, null) == 2, "mixed preset removed");
            // Both buffers have plates and wire. Choose plates (the second material) and keep both wire lots.
            east.setInventorySlotContents(1, plates.copy());
            inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
            BufferRoute two = open();
            require(two.preview().combinations.size() == 2, "two distinct pooled options");
            require(
                two.confirm(mixedRequest(two.preview(), 1, 0, 3, 4)) && count(inlet, plates) == 6
                    && count(inlet, wires) == 1
                    && count(north, wires) == 2
                    && count(east, wires) == 2
                    && count(north, plates) == 0
                    && count(east, plates) == 0
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "selected second material");
            north.setInventorySlotContents(1, plates.copy());
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            inlet.setInventorySlotContents(1, null);
            machine.setInventorySlotContents(slot, GTUtility.getIntegratedCircuit(1));
            BufferRoute shared = open();
            require(
                shared.confirm(mixedRequest(shared.preview(), 0, 0, 3, 10)) && count(inlet, wires) == 5
                    && count(north, plates) == 2
                    && count(east, wires) == 1
                    && FabricationUI.INSTANCE.takeTransfer(owner) != null,
                "mixed shared stock");
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            east.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
            BufferRoute direct = open();
            Selection alternate = mixedRequest(direct.preview(), 0, 0, 3, 10);
            require(
                direct.confirm(
                    direct.preview()
                        .suggested())
                    && !direct.confirm(alternate)
                    && count(inlet, plates) == 2
                    && count(inlet, wires) == 4
                    && count(north, wires) == 2
                    && count(east, wires) == 0
                    && FabricationUI.INSTANCE.takeTransfer(owner) == null,
                "ordinary mode retained");
        } finally {
            owner.getEntityData()
                .setTag(EntityPlayerMP.PERSISTED_NBT_TAG, original);
            machine.setInventorySlotContents(slot, selector);
            north.setInventorySlotContents(0, plates);
            east.setInventorySlotContents(0, wires);
            north.setInventorySlotContents(1, null);
            east.setInventorySlotContents(1, null);
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
        }
        require(intact(), "mixed fixture restored");
        System.out.println(
            "GTIE PASS: M1ab mixed buffers, two materials, held and shared, ordinary, stale, denied, packet and replay");
    }

    private void checkReceivingCharge(FabricationPair source, StageWork job) {
        long bendEU = bender.getStoredEU(), wireEU = mill.getStoredEU();
        try {
            require(bender.setStoredEU(21503) && mill.setStoredEU(CHARGE), "receiver one short");
            BatchPower.Sample less = source.receiverPower(owner);
            require(
                less != null && less.press.stored == 21503
                    && less.mill.stored == CHARGE
                    && !job.coveredBy(less)
                    && less.press.fundedCycles(job.bends, job.perCycle(0)) == 0,
                "no pooled EU");
            require(bender.setStoredEU(21504) && mill.setStoredEU(19199), "short final wire");
            BatchPower.Sample partial = source.receiverPower(owner);
            require(
                partial != null && !job.coveredBy(partial)
                    && partial.mill.fundedCycles(job.draws, job.perCycle(1)) == 2,
                "two funded draws");
            require(mill.setStoredEU(19200), "exact drawing charge");
            BatchPower.Sample enough = source.receiverPower(owner);
            require(
                enough != null && job.coveredBy(enough)
                    && bender.getStoredEU() == 21504
                    && mill.getStoredEU() == 19200
                    && count(inlet, null) == 0,
                "live reserve without a load");
            System.out.println("GTIE PASS: M1br receiving charge 21503/21504 and 19199/19200, no pooled EU");
        } finally {
            bender.setStoredEU(bendEU);
            mill.setStoredEU(wireEU);
        }
    }

    // C needs two plates and three wires. One plate is already buffered, so the refill rounds up to two copper.
    private void checkPresetRefill(Pos pos, TileEntityChest chest, ItemStack wires, NBTTagCompound root) {
        ItemStack[] bag = owner.inventory.mainInventory, original = bag.clone();
        ItemStack copper = chest.getStackInSlot(0), steel = chest.getStackInSlot(1);
        NBTTagCompound preset = root.getCompoundTag(FabricationPreset.KEY);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int i = 0; i < bag.length; i++) if (i != owner.inventory.currentItem) bag[i] = null;
            ItemStack stocked = north.getStackInSlot(0);
            chest.setInventorySlotContents(1, null);
            checkCoveredRefill(
                pos,
                chest,
                new ItemStack[] { steel, copper },
                GTUtility.copyAmount(2, stocked),
                wires,
                packet);
            checkSeriesRefill(pos, chest, steel, copper, stocked, packet);
            north.setInventorySlotContents(0, stocked);
            bag[9] = null;
            System.out.println("GTIE PASS: M1cg mixed metals, each machine alone, empty or staged, stale and replay");
            for (int test = 0; test < 11; test++) {
                bag[10] = GTUtility.copyAmount(4, steel);
                bag[11] = GTUtility.copyAmount(1, copper);
                bag[12] = test == 0 ? null : GTUtility.copyAmount(3, copper);
                int left = test == 8 ? 0 : test == 9 ? 2 : 1;
                chest.setInventorySlotContents(0, null);
                chest.setInventorySlotContents(1, left == 0 ? null : GTUtility.copyAmount(left, steel));
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                if (left == 2) {
                    require(
                        source.openingForTool()
                            .shared(),
                        "lid keeps manual split");
                    source = FabricationPair.bind(owner, pos, chest);
                    source.preferRefill = true;
                }
                require(source.openingForTool() == null && source.canViewMaterials(owner), "refill view " + test);
                MaterialList list = source.materials();
                require(
                    list.fromPreset && list.deposit == (test != 0)
                        && list.staged(0) == left
                        && list.toDeposit(0) == (left == 0 ? 1 : 0)
                        && list.toDeposit(1) == 2
                        && list.bring(1) == (test == 0 ? 1 : 0),
                    "exact raw deficit " + test);
                packet.clear();
                list.write(packet);
                MaterialList copy = MaterialList.read(packet, owner.dimension);
                require(
                    copy != null && copy.fromPreset
                        && copy.deposit == list.deposit
                        && copy.transferCount() == list.transferCount()
                        && copy.staged(0) == left,
                    "preset refill packet");
                if (test == 1) bag[12] = GTUtility.copyAmount(2, copper);
                if (test == 2) chest.setInventorySlotContents(1, steel.copy());
                if (test == 3) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                if (test == 4) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 5) {
                    root.removeTag(FabricationPreset.KEY);
                    require(source.receiverPower(owner) == null, "withdraw power for removed preset");
                }
                if (test == 6) north.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
                if (test == 7) chest.setInventorySlotContents(5, GTUtility.copyAmount(1, copper));
                int carried = count(owner.inventory, copper), held = count(chest, copper), raw = count(chest, steel);
                boolean accept = test >= 8;
                require(source.deposit(list) == accept && !source.deposit(list), "preset refill recheck " + test);
                int add = accept && left == 0 ? 1 : 0;
                require(
                    count(owner.inventory, copper) == carried - (accept ? 2 : 0)
                        && count(owner.inventory, steel) == 4 - add
                        && count(chest, steel) == raw + add
                        && count(chest, copper) == held + (accept ? 2 : 0),
                    "refill conservation " + test);
                if (accept) {
                    FabricationPlan route = FabricationPair.bind(owner, pos, chest)
                        .openingPreview()
                        .goalRoute();
                    require(
                        route.supply.order(route)
                            .inputs() == 3,
                        "review after deposit, machines still idle");
                }
                bender.setOwnerUuid(owner.getUniqueID());
                root.setTag(FabricationPreset.KEY, preset);
                inlet.setInventorySlotContents(0, null);
                north.setInventorySlotContents(1, null);
                chest.setInventorySlotContents(5, null);
            }
            System.out
                .println("GTIE PASS: M1bu preset refill, shortage, empty, shared, changed stock, rights and replay");
        } finally {
            packet.release();
            System.arraycopy(original, 0, bag, 0, bag.length);
            chest.setInventorySlotContents(0, copper);
            chest.setInventorySlotContents(1, steel);
            chest.setInventorySlotContents(5, null);
            bender.setOwnerUuid(owner.getUniqueID());
            root.setTag(FabricationPreset.KEY, preset);
            inlet.setInventorySlotContents(0, null);
            north.setInventorySlotContents(1, null);
        }
    }

    // C asks for two plates and three wires. Refill the actual two stacks, even below one complete bend.
    private void checkPairedRefill(Pos pos, TileEntityChest chest, ItemStack wires, NBTTagCompound root) {
        ItemStack[] bag = owner.inventory.mainInventory, original = bag.clone();
        ItemStack copper = chest.getStackInSlot(0), steel = chest.getStackInSlot(1), plate = north.getStackInSlot(0);
        NBTTagCompound preset = root.getCompoundTag(FabricationPreset.KEY);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int i = 0; i < bag.length; i++) if (i != owner.inventory.currentItem) bag[i] = null;
            for (int test = 0; test < 11; test++) {
                boolean partial = test == 10;
                north.setInventorySlotContents(0, partial ? plate : null);
                chest.setInventorySlotContents(0, GTUtility.copyAmount(1, copper));
                chest.setInventorySlotContents(1, GTUtility.copyAmount(partial ? 3 : 1, steel));
                bag[10] = GTUtility.copyAmount(3, steel);
                bag[11] = test == 0 ? null : GTUtility.copyAmount(2, copper);
                FabricationPair pair = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = pair.openingForTool();
                FabricationPlan route = page.goalRoute();
                MaterialList list = page.refill;
                require(
                    route.slot(1) == 0 && route.supply.hasPair(route) == partial
                        && list == pair.materials()
                        && list.deposit == (test != 0)
                        && list.toDeposit(0) == (partial ? 0 : 1)
                        && list.toDeposit(1) == 1,
                    "two stacks " + test);
                packet.clear();
                page.write(packet);
                FabricationPlan copy = FabricationPlan.read(packet, owner.dimension);
                require(
                    copy != null && copy.refill.fromPreset
                        && copy.refill.deposit == list.deposit
                        && copy.refill.sameInlet(list)
                        && copy.refill.transferCount() == list.transferCount()
                        && copy.refill.pocket[1] == list.pocket[1],
                    "paired refill packet");
                if (test == 0) {
                    packet.readerIndex(0);
                    packet.setByte(packet.writerIndex() - 1, 1);
                    require(FabricationPlan.read(packet, owner.dimension) == null, "no unfunded deposit");
                    packet.readerIndex(0);
                    packet.writerIndex(packet.writerIndex() - 1);
                    require(FabricationPlan.read(packet, owner.dimension) == null, "no truncated deposit");
                }
                if (test == 1) bag[10] = GTUtility.copyAmount(2, steel);
                if (test == 2) chest.setInventorySlotContents(0, copper.copy());
                if (test == 3) chest.setInventorySlotContents(1, GTUtility.copyAmount(2, steel));
                if (test == 4) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                if (test == 5) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 6) root.removeTag(FabricationPreset.KEY);
                if (test == 7) north.setInventorySlotContents(0, plate);
                if (test == 8) chest.setInventorySlotContents(2, GTUtility.copyAmount(1, steel));
                int cu = count(chest, copper), rawSteel = count(chest, steel);
                int carried = count(owner.inventory, copper), spare = count(owner.inventory, steel);
                boolean accept = test >= 9;
                require(pair.deposit(list) == accept && !pair.deposit(list), "paired recheck and replay " + test);
                int add = accept && !partial ? 1 : 0;
                require(
                    count(chest, copper) == cu + (accept ? 1 : 0) && count(chest, steel) == rawSteel + add
                        && count(owner.inventory, copper) == carried - (accept ? 1 : 0)
                        && count(owner.inventory, steel) == spare - add,
                    "paired conservation " + test);
                if (accept) {
                    FabricationPlan next = FabricationPair.bind(owner, pos, chest)
                        .openingForTool()
                        .goalRoute();
                    require(
                        next.supply.order(next)
                            .inputs() == (partial ? 3 : 4),
                        "separate load after refill");
                }
                chest.setInventorySlotContents(2, null);
                inlet.setInventorySlotContents(0, null);
                bender.setOwnerUuid(owner.getUniqueID());
                root.setTag(FabricationPreset.KEY, preset);
            }
            System.out
                .println("GTIE PASS: M1bv paired refill, minimum, surplus, stale slots, rights, packet and replay");
        } finally {
            packet.release();
            System.arraycopy(original, 0, bag, 0, bag.length);
            chest.setInventorySlotContents(0, copper);
            chest.setInventorySlotContents(1, steel);
            chest.setInventorySlotContents(2, null);
            inlet.setInventorySlotContents(0, null);
            north.setInventorySlotContents(0, plate);
            bender.setOwnerUuid(owner.getUniqueID());
            root.setTag(FabricationPreset.KEY, preset);
        }
    }

    // The receiver needs one bend and three draws. A single copper ingot can only supply two draws.
    private void checkShortSupply(Pos pos, TileEntityChest chest, BaseMetaTileEntity draw, ItemStack wires) {
        ItemStack copper = chest.getStackInSlot(0);
        long first = plateMachine.getStoredEU(), second = draw.getStoredEU(), third = bender.getStoredEU(),
            fourth = mill.getStoredEU();
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int test = 0; test < 5; test++) {
                chest.setInventorySlotContents(0, GTUtility.copyAmount(1, copper));
                require(
                    plateMachine.setStoredEU(5376) && draw.setStoredEU(4096)
                        && bender.setStoredEU(21504)
                        && mill.setStoredEU(19200),
                    "limited input charge");
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                FabricationPlan route = page.goalRoute();
                require(
                    route != null && route.slot(1) == 0
                        && route.supply.order(route) == null
                        && route.supply.requiredFeed(route, 0) == 1
                        && route.supply.requiredFeed(route, 1) == 2,
                    "full quote cannot be loaded");
                packet.clear();
                page.write(packet);
                FabricationPlan copy = FabricationPlan.read(packet, owner.dimension);
                require(copy != null && !packet.isReadable(), "short material display");
                FabricationPlan client = copy.goalRoute();
                FabricationPlan smaller = client.supply.fit(client, source.power(owner), source.receiverPower(owner));
                require(
                    smaller != null && smaller.inputs() == 2
                        && smaller.supply.processing.bends == 1
                        && smaller.supply.processing.draws == 2
                        && smaller.supply.missing(0) == 1
                        && smaller.supply.missing(1) == 2,
                    "short material preview");
                packet.clear();
                packet.writeLong(17)
                    .writeByte(1)
                    .writeByte(2);
                FabricationUI.Command command = FabricationUI.Command.read(page, FabricationUI.PORTION, 17, packet);
                require(command != null && command.order.same(smaller), "server rebuilds short load");
                if (test == 0) chest.setInventorySlotContents(0, null);
                if (test == 1) chest.setInventorySlotContents(0, copper.copy());
                if (test == 2) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                if (test == 3) mill.setStoredEU(12799);
                if (test == 4) bender.setOwnerUuid(UUID.randomUUID());
                int held = count(chest, null), buffered = count(north, null);
                require(
                    !source.submit(command.order, false, true) && !source.submit(command.order, false, true)
                        && count(chest, null) == held
                        && count(north, null) == buffered,
                    "reject changed short order and replay " + test);
                inlet.setInventorySlotContents(0, null);
            }
            System.out.println("GTIE PASS: M1bt stock-limited pair, reverse slots, changed inputs, rights and EU");
        } finally {
            packet.release();
            chest.setInventorySlotContents(0, copper);
            inlet.setInventorySlotContents(0, null);
            bender.setOwnerUuid(owner.getUniqueID());
            plateMachine.setStoredEU(first);
            draw.setStoredEU(second);
            bender.setStoredEU(third);
            mill.setStoredEU(fourth);
        }
    }

    private void checkPortion(Pos pos, TileEntityChest chest, BaseMetaTileEntity draw, ItemStack wires) {
        long first = plateMachine.getStoredEU(), second = draw.getStoredEU(), third = bender.getStoredEU(),
            fourth = mill.getStoredEU();
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int test = 0; test < 5; test++) {
                require(
                    plateMachine.setStoredEU(5376) && draw.setStoredEU(4096)
                        && bender.setStoredEU(21504)
                        && mill.setStoredEU(12800),
                    "portion charge");
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                FabricationPlan route = page.goalRoute();
                FabricationPlan part = route.supply.fit(route, source.power(owner), source.receiverPower(owner));
                require(
                    part != null && part.inputs() == 2
                        && part.supply.required[0] == 2
                        && part.supply.required[1] == 2
                        && part.supply.missing(0) == 1
                        && part.supply.missing(1) == 2,
                    "whole cycles after stock");
                if (test == 0) {
                    for (int[] args : new int[][] { { 1, 3 }, { 2, 2 }, { 0, 2 }, { 1, 4 }, { 1, 0 } }) {
                        packet.clear();
                        packet.writeLong(7)
                            .writeByte(args[0])
                            .writeByte(args[1]);
                        require(FabricationUI.Command.read(page, FabricationUI.PORTION, 7, packet) == null, "bad part");
                    }
                }
                packet.clear();
                packet.writeLong(7)
                    .writeByte(1)
                    .writeByte(2);
                require(FabricationUI.Command.read(page, FabricationUI.PORTION, 8, packet) == null, "expired part");
                packet.setIndex(0, 9);
                require(FabricationUI.Command.read(page, FabricationUI.PORTION, 7, packet) == null, "short part");
                packet.setIndex(0, 10);
                packet.writeByte(0);
                require(FabricationUI.Command.read(page, FabricationUI.PORTION, 7, packet) == null, "long part");
                packet.setIndex(0, 10);
                FabricationUI.Command command = FabricationUI.Command.read(page, FabricationUI.PORTION, 7, packet);
                require(
                    command != null && command.onCharge && !command.saveOnly && command.order.same(part),
                    "server part");
                if (test == 0) mill.setStoredEU(12799);
                if (test == 1) plateMachine.setStoredEU(5375);
                if (test == 2) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                if (test == 3) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 4) {
                    north.setInventorySlotContents(1, GTUtility.copyAmount(2, wires));
                    FabricationPair covered = FabricationPair.bind(owner, pos, chest);
                    FabricationPlan topUp = covered.openingPreview()
                        .goalRoute();
                    FabricationPlan only = topUp.supply.fit(topUp, covered.power(owner), covered.receiverPower(owner));
                    require(only != null && only.single == 0 && only.inputs() == 1, "covered partial draw");
                }
                require(
                    !source.submit(command.order, false, true) && !source.submit(command.order, false, true)
                        && count(chest, null) == 6,
                    "stale part " + test);
                bender.setOwnerUuid(owner.getUniqueID());
                inlet.setInventorySlotContents(0, null);
                north.setInventorySlotContents(1, null);
            }
            System.out
                .println("GTIE PASS: M1bs smaller pair, covered wire, packet, stock, rights and both charge drops");
        } finally {
            packet.release();
            bender.setOwnerUuid(owner.getUniqueID());
            inlet.setInventorySlotContents(0, null);
            north.setInventorySlotContents(1, null);
            plateMachine.setStoredEU(first);
            draw.setStoredEU(second);
            bender.setStoredEU(third);
            mill.setStoredEU(fourth);
        }
    }

    // The real north producer has already emptied its machines. Reverse the ingot slots and
    // leave its output one plate short. No ticks elapse between a load and restoring this fixture.
    private void checkProduction() {
        Pos pos = new Pos(origin.dimension, origin.x - 1, origin.y, origin.z - 2);
        TileEntityChest chest = (TileEntityChest) owner.worldObj.getTileEntity(pos.x, pos.y, pos.z);
        BaseMetaTileEntity draw = (BaseMetaTileEntity) owner.worldObj.getTileEntity(origin.x, pos.y, pos.z);
        MTEBasicMachine a = (MTEBasicMachine) plateMachine.getMetaTileEntity(),
            b = (MTEBasicMachine) draw.getMetaTileEntity();
        MTEBasicMachine receiver = (MTEBasicMachine) bender.getMetaTileEntity();
        ItemStack circuit = receiver.getStackInSlot(receiver.getCircuitSlot());
        ItemStack plates = north.getStackInSlot(0)
            .copy(),
            wires = east.getStackInSlot(0)
                .copy();
        ItemStack steel = FabricationSmoke.input(0),
            copper = GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Copper, 4);
        long energy = plateMachine.getStoredEU() + draw.getStoredEU();
        NBTTagCompound root = owner.getEntityData()
            .getCompoundTag(EntityPlayerMP.PERSISTED_NBT_TAG);
        NBTTagCompound original = (NBTTagCompound) root.copy();
        require(
            count(chest, null) == 0 && a.getStackInSlot(a.getInputSlot()) == null
                && b.getStackInSlot(b.getInputSlot()) == null,
            "empty producer");
        try {
            root.removeTag(FabricationPreset.KEY);
            inlet.setInventorySlotContents(0, plates.copy());
            inlet.setInventorySlotContents(1, GTUtility.copyAmount(3, wires));
            FabricationPair pair = FabricationPair.bind(owner, origin, inlet);
            require(
                pair.submit(
                    pair.preview()
                        .select(1, 3),
                    true),
                "downstream demand");
            NBTTagCompound preset = (NBTTagCompound) root.getCompoundTag(FabricationPreset.KEY)
                .copy();
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
            chest.setInventorySlotContents(0, copper.copy());
            chest.setInventorySlotContents(1, steel.copy());
            east.setInventorySlotContents(0, null);
            north.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            checkTotals(pos, chest, a, b, wires, root);
            checkSharedSupply(pos, chest, a, b, wires, root);
            checkSingleInput(pos, chest, a, b, wires);
            checkTopUp(pos, chest, a, b, wires);
            checkPortion(pos, chest, draw, wires);
            checkShortSupply(pos, chest, draw, wires);
            checkPresetRefill(pos, chest, wires, root);
            checkPairedRefill(pos, chest, wires, root);
            checkProductionBatches(pos, chest, a, b, root);
            for (int test = 0; test < 7; test++) {
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                FabricationPlan route = page == null ? null : page.goalRoute();
                require(
                    route != null && route.supply != null
                        && route.supply.destination.equals(origin)
                        && route.target(0) == 1
                        && route.target(1) == 3,
                    "producer shortage " + test);
                FabricationPlan order = route.select(1, 2);
                require(
                    order != null && order.inputs() == 3 && order.lanes[1].forecast.stackSize == 4,
                    "whole upstream cycles");
                if (test == 0) {
                    checkProductionPacket(page, route);
                    checkReceivingCharge(source, route.supply.processing);
                    StageWork next = route.supply.processing;
                    StageWork first = new StageWork(order);
                    require(
                        next.bends == 1 && next.draws == 3
                            && first.duration() == 50
                            && next.press() == 56
                            && next.mill() == 150
                            && first.through(next) == 200
                            && first.energy() + next.energy() == 49280,
                        "saved stages use the installed recipes");
                    System.out.println("GTIE PASS: M1bq saved stages 50 + 150 ticks, 49280 EU");
                }
                if (test == 0) north.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
                if (test == 1) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                if (test == 2) root.removeTag(FabricationPreset.KEY);
                if (test == 3) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 4)
                    receiver.setInventorySlotContents(receiver.getCircuitSlot(), GTUtility.getIntegratedCircuit(1));
                if (test == 5) chest.setInventorySlotContents(0, GTUtility.copyAmount(3, copper));
                try {
                    if (test >= 2 && test <= 4)
                        require(source.receiverPower(owner) == null, "withdraw receiver " + test);
                    if (test == 6) require(source.receiverPower(owner) != null, "receiver restored");
                    require(source.confirm(order) == (test == 6) && !source.confirm(order), "recheck demand " + test);
                } finally {
                    bender.setOwnerUuid(owner.getUniqueID());
                    receiver.setInventorySlotContents(receiver.getCircuitSlot(), circuit);
                    root.setTag(FabricationPreset.KEY, preset.copy());
                    north.setInventorySlotContents(1, null);
                    inlet.setInventorySlotContents(0, null);
                }
                require(
                    count(chest, steel) == (test == 6 ? 1 : 2)
                        && count(chest, copper) == (test == 6 ? 2 : test == 5 ? 3 : 4)
                        && count(north, plates) == 1
                        && count(inlet, null) == 0
                        && plateMachine.getStoredEU() + draw.getStoredEU() == energy,
                    "upstream balance");
                if (test == 5) chest.setInventorySlotContents(0, copper.copy());
            }
            require(
                ItemStack.areItemStacksEqual(a.getStackInSlot(a.getInputSlot()), GTUtility.copyAmount(1, steel))
                    && ItemStack
                        .areItemStacksEqual(b.getStackInSlot(b.getInputSlot()), GTUtility.copyAmount(2, copper)),
                "physical load");
        } finally {
            a.setInventorySlotContents(a.getInputSlot(), null);
            b.setInventorySlotContents(b.getInputSlot(), null);
            owner.getEntityData()
                .setTag(EntityPlayerMP.PERSISTED_NBT_TAG, original);
            north.setInventorySlotContents(0, plates);
            east.setInventorySlotContents(0, wires);
            chest.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(1, null);
        }
        require(intact(), "producer fixture restored");
        System.out
            .println("GTIE PASS: M1ae downstream preset, stock, 1+2 cycles, changed recipe, rights, packet and replay");
    }

    private void checkTotals(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack wires, NBTTagCompound root) {
        ItemStack oldCopper = chest.getStackInSlot(0), steel = chest.getStackInSlot(1),
            oldPlate = north.getStackInSlot(0);
        ItemStack plate = GTOreDictUnificator.get(OrePrefixes.plate, Materials.Copper, 1);
        NBTTagCompound preset = (NBTTagCompound) root.getCompoundTag(FabricationPreset.KEY)
            .copy();
        try {
            root.removeTag(FabricationPreset.KEY);
            // Two different inputs still quote their own real recipes.
            chest.setInventorySlotContents(0, steel.copy());
            chest.setInventorySlotContents(1, oldCopper.copy());
            FabricationPlan two = FabricationPair.bind(owner, pos, chest)
                .openingPreview();
            require(
                two.stock != null && two.stock.buffered[0] == 1
                    && two.stock.topUp(two, 2, 3)
                        .inputs() == 3,
                "two feeds without a preset");
            checkChargeBatch(pos, chest, bend, draw);
            checkChargeTotals(pos, chest, bend, draw, wires);
            checkSplitReceipt(pos, chest, bend, draw, wires);
            checkSingleCharge(pos, chest, bend, draw, wires);
            chest.setInventorySlotContents(1, null);
            for (int test = 0; test < 8; test++) {
                chest.setInventorySlotContents(0, GTUtility.copyAmount(6, oldCopper));
                inlet.setInventorySlotContents(0, plate.copy());
                north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                require(
                    page.shared() && page.stock != null && page.stock.buffered[1] == 1 && page.stock.held[0] == 1,
                    "local stock");
                if (test == 0) checkTotalsPacket(page);
                boolean only = test == 7;
                if (only) checkRepeatPacket(page);
                else require(page.previousTotals == null, "rejected loads cannot seed a repeat");
                FabricationPlan load = page.stock.topUp(page, only ? 1 : 3, only ? 3 : 4);
                require(
                    load.inputs() == (only ? 1 : 4) && load.lanes[1].forecast.stackSize == (only ? 2 : 4),
                    "round the actual shortage");
                if (test == 0) inlet.setInventorySlotContents(0, null);
                if (test == 1) north.setInventorySlotContents(0, null);
                if (test == 2) chest.setInventorySlotContents(0, GTUtility.copyAmount(5, oldCopper));
                if (test == 3) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 4) root.setTag(FabricationPreset.KEY, preset.copy());
                if (test == 5) load.stock.required[0] = 4;
                boolean accept = test >= 6;
                try {
                    require(source.confirm(load) == accept && !source.confirm(load), "totals recheck " + test);
                    ItemStack bent = accept && !only ? GTUtility.copyAmount(2, oldCopper) : null;
                    ItemStack drawn = accept ? GTUtility.copyAmount(only ? 1 : 2, oldCopper) : null;
                    require(
                        count(chest, null) == (accept ? only ? 5 : 2 : test == 2 ? 5 : 6)
                            && ItemStack.areItemStacksEqual(bend.getStackInSlot(bend.getInputSlot()), bent)
                            && ItemStack.areItemStacksEqual(draw.getStackInSlot(draw.getInputSlot()), drawn)
                            && count(north, wires) == (test == 1 ? 0 : 1)
                            && count(inlet, plate) == (test == 0 ? 0 : 1)
                            && root.hasKey(FabricationPreset.KEY) == (test == 4),
                        "single debit and unchanged receiver " + test);
                } finally {
                    bender.setOwnerUuid(owner.getUniqueID());
                    root.removeTag(FabricationPreset.KEY);
                    bend.setInventorySlotContents(bend.getInputSlot(), null);
                    draw.setInventorySlotContents(draw.getInputSlot(), null);
                }
            }
            checkRepeat(pos, chest, steel, wires, root, preset);
            checkOneIngot(pos, chest, plate, wires, bend, draw);
            checkCommonMaterial(pos, chest, oldCopper, plate, wires, bend, draw);
            checkMixedExchange(pos, chest, bend, draw, oldCopper, wires);
            for (int left = 0; left <= 2; left++) {
                checkDepleted(pos, chest, bend, draw, oldCopper, wires, left, false);
                checkDepleted(pos, chest, bend, draw, oldCopper, wires, left, true);
            }
            checkMonitor(pos, chest, bend, draw, oldCopper);
            checkRemaining(pos, chest, bend, draw, oldCopper, wires, root, preset);
        } finally {
            root.setTag(FabricationPreset.KEY, preset);
            chest.setInventorySlotContents(0, oldCopper);
            chest.setInventorySlotContents(1, steel);
            inlet.setInventorySlotContents(0, null);
            north.setInventorySlotContents(0, oldPlate);
        }
        System.out.println("GTIE PASS: M1ai totals 3/4 and 1/3, two feeds, stale, denied, preset, packet and replay");
    }

    private void checkChargeBatch(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw) {
        ItemStack steel = chest.getStackInSlot(0)
            .copy(),
            copper = chest.getStackInSlot(1)
                .copy();
        BaseMetaTileEntity mill = (BaseMetaTileEntity) draw.getBaseMetaTileEntity();
        long oldPress = plateMachine.getStoredEU(), oldMill = mill.getStoredEU();
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int test = 0; test < 4; test++) {
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                FabricationPlan request = page.select(2, 4);
                require(request != null && plateMachine.setStoredEU(5375) && mill.setStoredEU(8895), "charge setup");
                require(
                    source.power(owner)
                        .fit(request) == null,
                    "do not omit the press");
                require(plateMachine.setStoredEU(5376), "charge one press cycle");
                FabricationPlan selected = source.power(owner)
                    .fit(request);
                require(
                    selected != null && selected.inputs() == 4
                        && selected.lanes[0].cycles == 1
                        && selected.lanes[1].forecast.stackSize == 6
                        && request.inputs() == 6,
                    "manual 1+3, original 2+4");
                int id = FabricationUI.ON_CHARGE;
                buf.clear();
                buf.writeLong(17)
                    .writeByte(1)
                    .writeByte(3);
                require(FabricationUI.Command.read(page, id, 18, buf) == null, "stale charge revision");
                buf.readerIndex(0);
                buf.writeByte(0);
                require(FabricationUI.Command.read(page, id, 17, buf) == null, "charge trailing bytes");
                buf.setIndex(0, 10);
                FabricationUI.Command command = FabricationUI.Command.read(page, id, 17, buf);
                require(
                    command != null && !command.saveOnly
                        && command.onCharge
                        && selected.same(command.order)
                        && !buf.isReadable(),
                    "bounded manual charge selection");
                if (test == 0) require(mill.setStoredEU(7295), "one below the third start");
                if (test == 1) plateMachine.setOwnerUuid(UUID.randomUUID());
                if (test == 2) require(plateMachine.setStoredEU(5375), "one below final debit");
                require(
                    source.submit(command.order, command.saveOnly, command.onCharge) == (test == 3)
                        && !source.confirm(selected),
                    "charge and access rechecked once");
                plateMachine.setOwnerUuid(owner.getUniqueID());
                require(
                    count(chest, steel) == (test == 3 ? 1 : 2) && count(chest, copper) == (test == 3 ? 1 : 4)
                        && count(plateMachine, steel) == (test == 3 ? 1 : 0)
                        && count(mill, copper) == (test == 3 ? 3 : 0)
                        && mill.getStoredEU() == (test == 0 ? 7295 : 8895)
                        && plateMachine.getStoredEU() == (test == 2 ? 5375 : 5376),
                    "no partial load or advance debit");
            }
        } finally {
            buf.release();
            plateMachine.setOwnerUuid(owner.getUniqueID());
            plateMachine.setStoredEU(oldPress);
            mill.setStoredEU(oldMill);
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            chest.setInventorySlotContents(0, steel);
            chest.setInventorySlotContents(1, copper);
        }
        System.out.println("GTIE PASS: M1bk manual 2+4 to 1+3, empty lane, stale charge, rights and replay");
    }

    private void checkChargeTotals(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack wires) {
        ItemStack steel = chest.getStackInSlot(0)
            .copy(),
            copper = chest.getStackInSlot(1)
                .copy(),
            plate = north.getStackInSlot(0)
                .copy(),
            previous = north.getStackInSlot(1);
        BaseMetaTileEntity mill = (BaseMetaTileEntity) draw.getBaseMetaTileEntity();
        long oldPress = plateMachine.getStoredEU(), oldMill = mill.getStoredEU();
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            require(previous == null && plateMachine.setStoredEU(5376), "setup totals");
            for (int test = 0; test < 3; test++) {
                require(mill.setStoredEU(8895), "charge mill for three");
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                FabricationPlan full = page.stock.topUp(page, 3, 7);
                FabricationPlan part = source.power(owner)
                    .fit(full);
                require(
                    part != null && part.inputs() == 4
                        && part.stock.same(full.stock)
                        && full.inputs() == 6
                        && part.stock.missing(1) == 7,
                    "retain both stock goals");
                int id = FabricationUI.TOTALS_ON_CHARGE;
                for (int[] invalid : new int[][] { { 0, 3 }, { 1, 0 }, { 3, 3 }, { 1, 5 } }) {
                    buf.clear();
                    buf.writeLong(12)
                        .writeByte(3)
                        .writeByte(7)
                        .writeByte(invalid[0])
                        .writeByte(invalid[1]);
                    require(FabricationUI.Command.read(page, id, 12, buf) == null, "omit or enlarge a lane");
                }
                buf.clear();
                buf.writeLong(12)
                    .writeByte(3)
                    .writeByte(7)
                    .writeByte(1)
                    .writeByte(3);
                require(FabricationUI.Command.read(page, id, 13, buf) == null, "wrong totals revision");
                buf.readerIndex(0);
                FabricationUI.Command cmd = FabricationUI.Command.read(page, id, 12, buf);
                require(
                    cmd != null && cmd.onCharge
                        && !cmd.saveOnly
                        && part.same(cmd.order)
                        && part.stock.same(cmd.order.stock)
                        && !buf.isReadable(),
                    "stock packet");
                if (test == 0) north.setInventorySlotContents(0, GTUtility.copyAmount(2, plate));
                if (test == 1) require(mill.setStoredEU(7295), "drop below next start");
                require(
                    source.submit(cmd.order, false, cmd.onCharge) == (test == 2) && !source.confirm(cmd.order),
                    "stock and power rechecked once");
                north.setInventorySlotContents(0, plate.copy());
                require(
                    count(chest, steel) + count(plateMachine, steel) == 2
                        && count(chest, copper) + count(mill, copper) == 4
                        && count(chest, null) == (test == 2 ? 2 : 6),
                    "conserved charge totals");
            }
            // Model the two physical receipts, then inspect the next quote without submitting it.
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, plate));
            north.setInventorySlotContents(1, GTUtility.copyAmount(6, wires));
            FabricationPlan rest = FabricationPair.bind(owner, pos, chest)
                .openingPreview();
            require(
                rest != null && rest.previousTotals[0] == 3
                    && rest.previousTotals[1] == 7
                    && rest.stock.topUp(rest, 3, 7)
                        .inputs() == 2
                    && count(chest, null) == 2,
                "only two remaining cycles");
        } finally {
            buf.release();
            FabricationPair.clearTotals();
            plateMachine.setStoredEU(oldPress);
            mill.setStoredEU(oldMill);
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            chest.setInventorySlotContents(0, steel);
            chest.setInventorySlotContents(1, copper);
            north.setInventorySlotContents(0, plate);
            north.setInventorySlotContents(1, previous);
        }
        System.out.println("GTIE PASS: M1bl targets 3/7, charged 1+3, remaining 1+1, stale stock, power and replay");
    }

    private void checkSplitReceipt(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack wires) {
        ItemStack steel = chest.getStackInSlot(0)
            .copy(),
            copper = chest.getStackInSlot(1)
                .copy(),
            plate = north.getStackInSlot(0)
                .copy();
        ItemStack[] bag = owner.inventory.mainInventory, original = bag.clone();
        BaseMetaTileEntity mill = (BaseMetaTileEntity) draw.getBaseMetaTileEntity();
        long oldPress = plateMachine.getStoredEU(), oldMill = mill.getStoredEU();
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            require(north.getStackInSlot(1) == null && inlet.getStackInSlot(0) == null, "split stock setup");
            for (boolean exact : new boolean[] { false, true }) {
                FabricationPair.clearTotals();
                for (int i = 0; i < bag.length; i++) if (i != owner.inventory.currentItem) bag[i] = null;
                chest.setInventorySlotContents(0, steel.copy());
                chest.setInventorySlotContents(1, copper.copy());
                north.setInventorySlotContents(0, plate.copy());
                north.setInventorySlotContents(1, null);
                inlet.setInventorySlotContents(0, plate.copy());
                require(plateMachine.setStoredEU(5376) && mill.setStoredEU(8895), "split charge");
                FabricationPair first = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = first.openingPreview();
                FabricationPlan partial = first.power(owner)
                    .fit(page.stock.topUp(page, 4, 7));
                require(partial.inputs() == 4 && first.submit(partial, false, true), "split first load");
                bend.setInventorySlotContents(bend.getInputSlot(), null);
                draw.setInventorySlotContents(draw.getInputSlot(), null);
                north.setInventorySlotContents(0, GTUtility.copyAmount(2, plate));
                north.setInventorySlotContents(1, GTUtility.copyAmount(6, wires));
                FabricationPair rest = FabricationPair.bind(owner, pos, chest);
                FabricationPlan available = rest.openingPreview();
                require(
                    available.previousTotals[0] == 4 && available.previousTotals[1] == 7
                        && rest.materials() == null
                        && rest.confirm(available.stock.topUp(available, 4, 7)),
                    "split last load");
                bend.setInventorySlotContents(bend.getInputSlot(), null);
                draw.setInventorySlotContents(draw.getInputSlot(), null);
                north.setInventorySlotContents(0, GTUtility.copyAmount(3, plate));
                FabricationPair waiting = FabricationPair.bind(owner, pos, chest);
                require(waiting.openingPreview() == null && waiting.materials().pickup == null, "wait for last wires");
                north.setInventorySlotContents(1, GTUtility.copyAmount(8, wires));
                for (int n = 0; n < 4; n++) {
                    FabricationPair offer = FabricationPair.bind(owner, pos, chest);
                    require(offer.openingPreview() == null, "empty split inlet");
                    MaterialList list = offer.materials();
                    buf.clear();
                    list.write(buf);
                    MaterialList decoded = MaterialList.read(buf, owner.dimension);
                    require(
                        decoded.pickup.counts[0] == 2 && decoded.pickup.counts[1] == 8
                            && decoded.exact.total() == 9
                            && !buf.isReadable(),
                        "cumulative pickup review");
                    if (n == 0) inlet.setInventorySlotContents(0, null);
                    if (n == 1) north.setInventorySlotContents(1, GTUtility.copyAmount(7, wires));
                    if (n == 2) north.setOwnerUuid(UUID.randomUUID());
                    require(
                        offer.collect(list, exact) == (n == 3) && !offer.collect(list, !exact),
                        "split pickup once");
                    north.setOwnerUuid(owner.getUniqueID());
                    if (n == 0) inlet.setInventorySlotContents(0, plate.copy());
                    if (n == 1) north.setInventorySlotContents(1, GTUtility.copyAmount(8, wires));
                    if (n != 3) require(
                        count(owner.inventory, plate) == 0 && count(owner.inventory, wires) == 0
                            && count(north, plate) == 3
                            && count(north, wires) == 8,
                        "split rejection unchanged");
                }
                require(
                    count(north, plate) == 1 && count(inlet, plate) == 1
                        && count(north, wires) == (exact ? 1 : 0)
                        && count(owner.inventory, plate) == 2
                        && count(owner.inventory, wires) == (exact ? 7 : 8)
                        && count(chest, null) == 0
                        && plateMachine.getStoredEU() == 5376
                        && mill.getStoredEU() == 8895,
                    "split collection preserved earlier stock and EU");
                north.setInventorySlotContents(0, GTUtility.copyAmount(3, plate));
                north.setInventorySlotContents(1, GTUtility.copyAmount(8, wires));
                FabricationPair replay = FabricationPair.bind(owner, pos, chest);
                require(replay.openingPreview() == null && replay.materials().pickup == null, "spent split receipt");
            }
        } finally {
            buf.release();
            FabricationPair.clearTotals();
            System.arraycopy(original, 0, bag, 0, bag.length);
            north.setOwnerUuid(owner.getUniqueID());
            plateMachine.setStoredEU(oldPress);
            mill.setStoredEU(oldMill);
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            chest.setInventorySlotContents(0, steel);
            chest.setInventorySlotContents(1, copper);
            north.setInventorySlotContents(0, plate);
            north.setInventorySlotContents(1, null);
            inlet.setInventorySlotContents(0, null);
        }
        System.out
            .println("GTIE PASS: M1bm split pickup 2+8 or 2+7, prior plate in both stores, access, stale and replay");
    }

    private void checkSingleCharge(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack wires) {
        ItemStack steel = chest.getStackInSlot(0)
            .copy(),
            copper = chest.getStackInSlot(1)
                .copy(),
            plate = north.getStackInSlot(0)
                .copy();
        ItemStack[] bag = owner.inventory.mainInventory, original = bag.clone();
        BaseMetaTileEntity mill = (BaseMetaTileEntity) draw.getBaseMetaTileEntity();
        long oldPress = plateMachine.getStoredEU(), oldMill = mill.getStoredEU();
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int i = 0; i < bag.length; i++) if (i != owner.inventory.currentItem) bag[i] = null;
            chest.setInventorySlotContents(0, GTUtility.copyAmount(1, steel));
            require(plateMachine.setStoredEU(5376) && mill.setStoredEU(4096), "first single charge");
            FabricationPair start = FabricationPair.bind(owner, pos, chest);
            FabricationPlan base = start.openingPreview();
            FabricationPlan part = start.power(owner)
                .fit(base.stock.topUp(base, 2, 7));
            require(part.inputs() == 2 && start.submit(part, false, true), "initial pair before depletion");
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, plate));
            north.setInventorySlotContents(1, GTUtility.copyAmount(2, wires));
            require(plateMachine.setStoredEU(0), "covered Bender needs no charge");
            for (int n = 0; n < 4; n++) {
                require(mill.setStoredEU(5696), "two drawing cycles");
                FabricationPair next = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = next.openingPreview();
                int id = FabricationUI.REPEAT_ON_CHARGE;
                require(
                    page.recalled && page.single == 1
                        && page.supply.order(page)
                            .inputs() == 3,
                    "only copper left");
                for (int wrong : new int[] { 0, 4, 255 }) {
                    buf.clear();
                    buf.writeLong(42)
                        .writeByte(wrong);
                    require(FabricationUI.Command.read(page, id, 42, buf) == null, "invalid single cycle count");
                }
                buf.clear();
                buf.writeLong(42)
                    .writeByte(2)
                    .writeByte(1);
                require(FabricationUI.Command.read(page, id, 42, buf) == null, "trailing single byte");
                buf.setIndex(0, 9);
                require(FabricationUI.Command.read(page, id, 43, buf) == null, "stale single revision");
                buf.readerIndex(0);
                FabricationUI.Command cmd = FabricationUI.Command.read(page, id, 42, buf);
                require(
                    cmd != null && !buf.isReadable()
                        && cmd.onCharge
                        && cmd.order.single == 1
                        && cmd.order.inputs() == 2
                        && cmd.order.same(
                            next.power(owner)
                                .fit(page.supply.order(page))),
                    "only two active cycles");
                if (n == 0) require(mill.setStoredEU(5695), "lost one EU");
                if (n == 1) north.setInventorySlotContents(0, plate.copy());
                if (n == 2) plateMachine.setOwnerUuid(UUID.randomUUID());
                require(next.submit(cmd.order, false, true) == (n == 3) && !next.confirm(cmd.order), "single recheck");
                plateMachine.setOwnerUuid(owner.getUniqueID());
                if (n == 1) north.setInventorySlotContents(0, GTUtility.copyAmount(2, plate));
                require(
                    count(chest, copper) == (n == 3 ? 1 : 3) && count(mill, copper) == (n == 3 ? 2 : 0)
                        && count(plateMachine, steel) == 0
                        && plateMachine.getStoredEU() == 0,
                    "no unintended debit");
            }
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            north.setInventorySlotContents(1, GTUtility.copyAmount(6, wires));
            FabricationPair last = FabricationPair.bind(owner, pos, chest);
            FabricationPlan quote = last.openingPreview();
            require(
                quote.recalled && last.confirm(quote.supply.order(quote)) && count(chest, null) == 0,
                "last copper only");
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            north.setInventorySlotContents(1, GTUtility.copyAmount(8, wires));
            FabricationPair done = FabricationPair.bind(owner, pos, chest);
            require(
                done.openingPreview() == null && done.materials().pickup.total() == 9
                    && done.collect(done.materials(), false)
                    && count(owner.inventory, plate) == 1
                    && count(owner.inventory, wires) == 8
                    && count(north, plate) == 1
                    && count(north, wires) == 0,
                "three deliveries and one pickup");
        } finally {
            buf.release();
            FabricationPair.clearTotals();
            System.arraycopy(original, 0, bag, 0, bag.length);
            plateMachine.setOwnerUuid(owner.getUniqueID());
            plateMachine.setStoredEU(oldPress);
            mill.setStoredEU(oldMill);
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            chest.setInventorySlotContents(0, steel);
            chest.setInventorySlotContents(1, copper);
            north.setInventorySlotContents(0, plate);
            north.setInventorySlotContents(1, null);
        }
        System.out.println("GTIE PASS: M1bn depleted press, wire 2 of 3, low EU, stale, access, packet and pickup 1+8");
    }

    private void checkMonitor(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack copper) {
        FabricationPair pair = FabricationPair.bind(owner, pos, chest);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        long energy = plateMachine.getStoredEU(), millEnergy = draw.getBaseMetaTileEntity()
            .getStoredEU();
        require(
            pair.status(owner)
                .idle() && !new SectionStatus(pair).isAllowC2S(),
            "idle read-only section");
        BatchPower.Sample power = pair.power(owner);
        require(power != null && !new BatchPower(pair).isAllowC2S(), "read-only charge");
        power.write(buf);
        BatchPower.Sample received = BatchPower.Sample.read(buf);
        require(
            received != null && received.press.stored == energy
                && received.mill.stored == millEnergy
                && received.press.threshold == 4096
                && received.mill.threshold == 4096
                && received.press.capacity == 32768
                && received.mill.capacity == 32768
                && !buf.isReadable(),
            "HV power packet");
        buf.clear();
        north.setOwnerUuid(UUID.randomUUID());
        try {
            require(pair.power(owner) == null, "no power reading after lost buffer access");
        } finally {
            north.setOwnerUuid(owner.getUniqueID());
        }
        System.out.println("GTIE PASS: M1bi live HV charge, two start thresholds, owner and one-way packet");
        int oldRate = bend.mEUt, oldMillRate = draw.mEUt;
        ItemStack steel = GTUtility.copyAmount(1, FabricationSmoke.output(0)),
            wires = GTUtility.copyAmount(2, FabricationSmoke.input(1));
        FabricationPlan.Lane four = new FabricationPlan.Lane(
            1,
            GTUtility.copyAmount(4, copper),
            GTUtility.copyAmount(8, wires),
            64,
            25,
            null,
            null,
            4);
        BatchPower.Charge limited = BatchPower.Charge.of(8895, received.mill.capacity, received.mill.threshold);
        BatchPower.Charge exact = BatchPower.Charge.of(8896, received.mill.capacity, received.mill.threshold);
        require(
            limited.fundedCycles(four) == 3 && limited.fundedItems(four) == 6
                && exact.fundedCycles(four) == 4
                && exact.fundedItems(four) == 8
                && four.feed.stackSize == 4
                && four.forecast.stackSize == 8
                && energy == plateMachine.getStoredEU()
                && millEnergy == draw.getBaseMetaTileEntity()
                    .getStoredEU(),
            "whole cycles at the last start boundary");
        System.out.println("GTIE PASS: M1bj charge covers six then eight wires without edits or EU debit");
        require(bend.mOutputItems[0] == null && draw.mOutputItems[0] == null, "no native job");
        FabricationPair.clearTotals();
        try {
            bend.mOutputItems[0] = steel.copy();
            draw.mOutputItems[0] = wires.copy();
            draw.mEUt = 64;
            bend.mEUt = 384;
            bend.mProgresstime = -72;
            bend.mMaxProgresstime = 14;
            draw.mProgresstime = 7;
            draw.mMaxProgresstime = 25;
            SectionStatus.Snapshot live = pair.status(owner);
            require(
                live.press.state == SectionStatus.State.STALL && live.press.progress == 0
                    && live.mill.state == SectionStatus.State.RUNNING
                    && live.mill.progress == 7,
                "retry and running");
            live.write(buf);
            int size = buf.writerIndex();
            SectionStatus.Snapshot copy = SectionStatus.Snapshot.read(buf, owner.dimension);
            require(
                copy.press.duration == 14 && copy.mill.duration == 25
                    && copy.mill.progress == 7
                    && copy.mill.stored == millEnergy
                    && !buf.isReadable(),
                "live wire format");
            require(
                copy.totals == null && copy.press.rate == 384
                    && copy.mill.rate == 64
                    && ItemStack.areItemStacksEqual(copy.press.pending, steel)
                    && ItemStack.areItemStacksEqual(copy.mill.pending, wires)
                    && copy.mill.output == 0
                    && copy.press.output == 0,
                "pending without targets");
            require(
                copy.press.requiredEU() == 5376 && copy.press.missingEU() == Math.max(0, 5376 - energy)
                    && copy.mill.requiredEU() == 1152
                    && copy.mill.missingEU() == Math.max(0, 1152 - millEnergy),
                "retry energy excludes wait, separate mill reserve");
            require(
                copy.press.retryTicks == 73 && copy.press.canRetry() == (energy >= 384)
                    && copy.mill.retryTicks == 0
                    && !copy.mill.canRetry(),
                "retry delay and next debit");
            // Each row ends in a delay byte and a two-byte output clock. This reading has no targets.
            buf.setIndex(0, size);
            buf.setByte(size - 4, 1);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "running mill cannot be retrying");
            buf.setByte(size - 4, 0);
            // Both rows have a pending stack and an empty output, so their encodings are equal in size.
            int retryIndex = (size - 1) / 2 - 3;
            for (int invalid : new int[] { 0, 102 }) {
                buf.setIndex(0, size);
                buf.setByte(retryIndex, invalid);
                require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "invalid retry delay");
            }
            buf.setByte(retryIndex, 73);
            bend.mProgresstime = -100;
            require(pair.status(owner).press.retryTicks == 101, "first possible retry");
            bend.mProgresstime = -1;
            require(pair.status(owner).press.retryTicks == 2, "one free tick before debit");
            plateMachine.disableWorking();
            try {
                SectionStatus.Row paused = pair.status(owner).press;
                require(
                    paused.state == SectionStatus.State.DISABLED && paused.retryTicks == 0 && bend.mProgresstime == -1,
                    "no countdown while disabled");
            } finally {
                plateMachine.enableWorking();
            }
            bend.mProgresstime = -72;
            buf.setIndex(0, size - 1);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "truncated reading");
            buf.setIndex(0, size);
            buf.setShort(23, 513);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "rate above HV");
            buf.setIndex(0, size);
            buf.setShort(23, 384);
            buf.setByte(25, 65);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "oversized cycle product");
            buf.setByte(25, steel.stackSize);
            buf.setIndex(0, size);
            buf.setInt(1, -1);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "negative tick display");
            buf.clear();
            live.write(buf);
            buf.setByte(0, 255);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "unknown state");
            bend.mProgresstime = 2;
            SectionStatus.Row resumed = pair.status(owner).press;
            require(resumed.state == SectionStatus.State.RUNNING && resumed.retryTicks == 0, "progress resumed");
            require(pair.status(owner).press.requiredEU() == 4608, "only remaining productive ticks");
            bend.mMaxProgresstime = Integer.MAX_VALUE;
            require(pair.status(owner).press.requiredEU() == 384L * (Integer.MAX_VALUE - 2), "long cycle cost");
            bend.mMaxProgresstime = 14;
            bend.mOutputItems[0].setTagCompound(new NBTTagCompound());
            bend.mEUt = 0;
            SectionStatus.Row unknown = pair.status(owner).press;
            require(unknown.requiredEU() == -1 && unknown.missingEU() == -1, "unknown cycle cost");
            require(
                unknown.pending == null && unknown.rate == 0
                    && live.press.pending != null
                    && !live.press.pending.hasTagCompound()
                    && live.press.rate == 384,
                "unknown and isolated snapshot");
            bend.mOutputItems[0] = GTOreDictUnificator.get(OrePrefixes.plate, Materials.Copper, 1);
            bend.mEUt = 96;
            SectionStatus.Row changed = pair.status(owner).press;
            require(
                changed.rate == 96 && changed.pending.isItemEqual(bend.mOutputItems[0])
                    && !changed.pending.isItemEqual(steel)
                    && ItemStack.areItemStacksEqual(wires, draw.mOutputItems[0]),
                "new recipe replaces the old product");
            plateMachine.setOwnerUuid(UUID.randomUUID());
            require(pair.status(owner) == null && pair.power(owner) == null, "access revoked");
            plateMachine.setOwnerUuid(owner.getUniqueID());
            bend.mProgresstime = bend.mMaxProgresstime = 0;
            bend.setInventorySlotContents(bend.getOutputSlot(), copper.copy());
            SectionStatus.Row output = pair.status(owner).press;
            require(output.requiredEU() == -1 && output.missingEU() == -1, "no cost for a completed output");
            require(
                output.state == SectionStatus.State.OUTPUT && output.output == copper.stackSize
                    && output.pending == null
                    && output.rate == 0
                    && plateMachine.getStoredEU() == energy
                    && draw.getBaseMetaTileEntity()
                        .getStoredEU() == millEnergy
                    && ItemStack.areItemStacksEqual(copper, bend.getStackInSlot(bend.getOutputSlot())),
                "no debit or pickup");
            checkDelivery(pair, bend, steel, buf);
            checkSharedSpace(pair, bend, draw, steel, wires, buf);
        } finally {
            buf.release();
            plateMachine.setOwnerUuid(owner.getUniqueID());
            bend.setInventorySlotContents(bend.getOutputSlot(), null);
            bend.mProgresstime = bend.mMaxProgresstime = draw.mProgresstime = draw.mMaxProgresstime = 0;
            bend.mEUt = oldRate;
            draw.mEUt = oldMillRate;
            bend.mOutputItems[0] = draw.mOutputItems[0] = null;
        }
        require(
            pair.status(owner)
                .idle(),
            "ready again");
        System.out.println("GTIE PASS: M1bh retry countdown, energy, disabled, resumed, invalid clock");
        System.out.println("GTIE PASS: M1ay section progress, retry, resume, output, rights, packet, unchanged EU");
        System.out.println("GTIE PASS: M1bb independent remaining EU, reset, resume, long cycle and unknown");
        System.out.println("GTIE PASS: M1ba cycle output, rate, retry, no targets, recipe change and unknown");
    }

    private void checkSharedSpace(FabricationPair pair, MTEBasicMachine bend, MTEBasicMachine draw, ItemStack steel,
        ItemStack wires, PacketBuffer buf) {
        ItemStack[] original = new ItemStack[BufferOffer.SLOTS];
        for (int i = 0; i < original.length; i++) original[i] = north.getStackInSlot(i);
        int progress = draw.mProgresstime, duration = draw.mMaxProgresstime;
        boolean automatic = draw.mItemTransfer;
        ItemStack oldCycle = bend.mOutputItems[0];
        ItemStack plates = GTUtility.copyAmount(4, steel);
        try {
            draw.mProgresstime = draw.mMaxProgresstime = 0;
            draw.mItemTransfer = true;
            bend.setInventorySlotContents(bend.getOutputSlot(), plates.copy());
            draw.setInventorySlotContents(draw.getOutputSlot(), wires.copy());
            for (int i = 0; i < original.length; i++)
                north.setInventorySlotContents(i, i == 8 ? null : new ItemStack(Blocks.stone, 64));
            SectionStatus.Snapshot shared = pair.status(owner);
            require(
                shared.conflict && shared.press.delivery.fits == 4
                    && shared.mill.delivery.fits == 2
                    && shared.press.outputCheck(shared.conflict) == 0
                    && shared.mill.outputCheck(shared.conflict) == 0,
                "one shared slot");
            buf.clear();
            shared.write(buf);
            int size = buf.writerIndex();
            require(
                SectionStatus.Snapshot.read(buf, owner.dimension).conflict && !buf.isReadable(),
                "conflict without targets");
            buf.setIndex(0, size);
            buf.setByte(size - 1, 4);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "reserved section flags");
            draw.mItemTransfer = false;
            buf.clear();
            SectionStatus.Snapshot disabled = pair.status(owner);
            require(
                !disabled.conflict && disabled.mill.delivery.path == SectionOutput.Path.AUTO_OFF,
                "not a capacity issue");
            disabled.write(buf);
            buf.setByte(buf.writerIndex() - 1, 2);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "conflict needs two open paths");
            draw.mItemTransfer = true;
            north.setInventorySlotContents(26, GTUtility.copyAmount(61, steel));
            require(pair.status(owner).conflict, "not enough compatible space");
            north.setInventorySlotContents(26, GTUtility.copyAmount(60, steel));
            require(!pair.status(owner).conflict, "one full merge frees the common slot");
            north.setInventorySlotContents(26, null);
            SectionStatus.Snapshot free = pair.status(owner);
            require(!free.conflict, "two distinct empty slots");
            require(
                SectionStatus.Row.nextCheck(599) == 1 && SectionStatus.Row.nextCheck(600) == 600
                    && SectionStatus.Row.nextCheck(1202) == 598,
                "GT check boundary");
            buf.clear();
            free.write(buf);
            int bytes = buf.writerIndex();
            SectionStatus.Snapshot timed = SectionStatus.Snapshot.read(buf, owner.dimension);
            require(
                timed != null && timed.press.outputCheck(timed.conflict) == 600 - plateMachine.getTimer() % 600
                    && timed.mill.outputCheck(timed.conflict) == 600 - draw.getBaseMetaTileEntity()
                        .getTimer() % 600
                    && !buf.isReadable(),
                "independent GT clocks");
            // Mill countdown precedes the flags byte in this orderless reading.
            for (int invalid : new int[] { 0, 601 }) {
                buf.setIndex(0, bytes);
                buf.setShort(bytes - 3, invalid);
                require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "impossible GT check");
            }
            draw.setInventorySlotContents(draw.getOutputSlot(), GTUtility.copyAmount(2, steel));
            north.setInventorySlotContents(8, GTUtility.copyAmount(61, steel));
            north.setInventorySlotContents(26, GTUtility.copyAmount(62, steel));
            require(pair.status(owner).conflict, "five spaces for six matching plates");
            north.setInventorySlotContents(8, GTUtility.copyAmount(60, steel));
            require(
                !pair.status(owner).conflict && shared.conflict
                    && north.getStackInSlot(26).stackSize == 62
                    && north.getStackInSlot(8).stackSize == 60
                    && ItemStack.areItemStacksEqual(plates, bend.getStackInSlot(bend.getOutputSlot()))
                    && draw.getStackInSlot(draw.getOutputSlot()).stackSize == 2,
                "exact fit and no transfer");
            // Preview the two already rolled products before GT moves them into the output slots.
            draw.mMaxProgresstime = duration;
            bend.mMaxProgresstime = 14;
            bend.mOutputItems[0] = steel.copy();
            bend.setInventorySlotContents(bend.getOutputSlot(), null);
            draw.setInventorySlotContents(draw.getOutputSlot(), null);
            north.setInventorySlotContents(8, null);
            north.setInventorySlotContents(26, new ItemStack(Blocks.stone, 64));
            SectionStatus.Snapshot early = pair.status(owner);
            require(
                early.conflict && !early.hasOutput()
                    && early.checkRoute()
                    && early.press.preview()
                    && early.mill.preview()
                    && early.press.outputCheck(false) == 0
                    && early.press.delivery.product == null
                    && early.mill.delivery.product == null,
                "pending collision without credit");
            buf.clear();
            early.write(buf);
            int length = buf.writerIndex();
            SectionStatus.Snapshot reading = SectionStatus.Snapshot.read(buf, owner.dimension);
            require(
                reading != null && reading.conflict
                    && reading.mill.route.fits == 2
                    && reading.press.route.fits == 1
                    && ItemStack.areItemStacksEqual(reading.mill.route.product, wires)
                    && !buf.isReadable(),
                "preview packet");
            buf.setIndex(0, length);
            buf.setByte(33, 2);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "more room than cycle product");
            north.setInventorySlotContents(8, new ItemStack(Blocks.stone, 64));
            SectionStatus.Snapshot full = pair.status(owner);
            require(
                !full.hasOutput() && !full.conflict
                    && full.checkRoute()
                    && full.press.route.path == SectionOutput.Path.FULL,
                "preflight full");
            north.setInventorySlotContents(26, null);
            bend.setInventorySlotContents(bend.getOutputSlot(), plates.copy());
            SectionStatus.Snapshot mixed = pair.status(owner);
            require(
                mixed.conflict && mixed.press.routeCount() == 4
                    && !mixed.press.preview()
                    && mixed.press.pending.stackSize == 1
                    && mixed.mill.preview()
                    && mixed.mill.output == 0,
                "finished stack before current cycle");
            north.setInventorySlotContents(8, null);
            require(
                !pair.status(owner).conflict && north.getStackInSlot(26) == null
                    && draw.getStackInSlot(draw.getOutputSlot()) == null,
                "no reservation");
            System.out
                .println("GTIE PASS: M1bf preview two cycles, blocked before finish, real output first, no credit");
        } finally {
            bend.mMaxProgresstime = 0;
            bend.mOutputItems[0] = oldCycle;
            draw.mProgresstime = progress;
            draw.mMaxProgresstime = duration;
            draw.mItemTransfer = automatic;
            bend.setInventorySlotContents(bend.getOutputSlot(), null);
            draw.setInventorySlotContents(draw.getOutputSlot(), null);
            for (int i = 0; i < original.length; i++) north.setInventorySlotContents(i, original[i]);
        }
        System.out.println("GTIE PASS: M1bg periodic checks, both clocks, wrap, blocked and invalid readings");
        System.out.println("GTIE PASS: M1be shared HV buffer, independent slots, merges, packet and no movement");
    }

    private void checkDelivery(FabricationPair pair, MTEBasicMachine bend, ItemStack plate, PacketBuffer buf) {
        ItemStack[] before = new ItemStack[BufferOffer.SLOTS];
        for (int i = 0; i < before.length; i++) before[i] = north.getStackInSlot(i);
        int slot = bend.getOutputSlot();
        boolean automatic = bend.mItemTransfer;
        ItemStack finished = GTUtility.copyAmount(4, plate);
        try {
            bend.setInventorySlotContents(slot, finished.copy());
            bend.mItemTransfer = false;
            require(pair.status(owner).press.delivery.path == SectionOutput.Path.AUTO_OFF, "output switch");
            bend.mItemTransfer = true;
            plateMachine.setFrontFacing(NORTH);
            require(pair.status(owner).press.delivery.path == SectionOutput.Path.FACING, "wrong machine side");
            plateMachine.setFrontFacing(EAST);
            north.setFrontFacing(EAST);
            require(
                new FabricationOutlet(north).inspect(bend, WEST, null).path == SectionOutput.Path.INSERTION
                    && pair.status(owner) == null,
                "buffer rejects its back and invalidates section");
            north.setFrontFacing(UP);
            north.setOwnerUuid(UUID.randomUUID());
            require(pair.status(owner) == null, "revoked buffer owner");
            north.setOwnerUuid(owner.getUniqueID());
            for (int i = 0; i < before.length; i++) north.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
            require(pair.status(owner).press.delivery.path == SectionOutput.Path.FULL, "no configuration slot");
            north.setInventorySlotContents(26, GTUtility.copyAmount(62, plate));
            buf.clear();
            pair.status(owner)
                .write(buf);
            int size = buf.writerIndex();
            SectionStatus.Snapshot copy = SectionStatus.Snapshot.read(buf, owner.dimension);
            require(
                copy != null && copy.hasOutput()
                    && copy.press.delivery.path == SectionOutput.Path.PARTIAL
                    && copy.press.outputCheck(false) == 0
                    && copy.press.delivery.fits == 2
                    && ItemStack.areItemStacksEqual(copy.press.delivery.product, finished)
                    && copy.press.pending == null
                    && copy.mill.pending != null
                    && copy.mill.delivery.path == SectionOutput.Path.EMPTY
                    && !buf.isReadable(),
                "two of four fit next to the other live cycle");
            // No press cycle, so the delivery tag starts just after the absent pending stack.
            for (int i = 26; i <= 28; i++) {
                buf.setIndex(0, size);
                int original = buf.getUnsignedByte(i);
                buf.setByte(i, i == 26 ? 255 : 5);
                require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "invalid delivery byte " + i);
                buf.setByte(i, original);
            }
            require(
                north.getStackInSlot(26).stackSize == 62
                    && ItemStack.areItemStacksEqual(finished, bend.getStackInSlot(slot)),
                "no transfer while reading");
            north.setInventorySlotContents(0, GTUtility.copyAmount(62, plate));
            SectionOutput open = pair.status(owner).press.delivery;
            require(
                open.path == SectionOutput.Path.OPEN && open.fits == 4 && copy.press.delivery.fits == 2,
                "two compatible slots");
            bend.getStackInSlot(slot)
                .setTagCompound(new NBTTagCompound());
            SectionOutput unknown = pair.status(owner).press.delivery;
            require(
                unknown.path == SectionOutput.Path.UNKNOWN && unknown.product == null && !open.product.hasTagCompound(),
                "no NBT in report");
        } finally {
            plateMachine.setFrontFacing(EAST);
            north.setFrontFacing(UP);
            north.setOwnerUuid(owner.getUniqueID());
            bend.mItemTransfer = automatic;
            bend.setInventorySlotContents(slot, null);
            for (int i = 0; i < before.length; i++) north.setInventorySlotContents(i, before[i]);
        }
        System.out
            .println("GTIE PASS: M1bc output switch, direction, sided input, full, partial, open, rights and packet");
    }

    private void checkCommonMaterial(Pos pos, TileEntityChest chest, ItemStack copper, ItemStack plate, ItemStack wires,
        MTEBasicMachine bend, MTEBasicMachine draw) {
        ItemStack[] bag = owner.inventory.mainInventory;
        ItemStack before = bag[31], extra = bag[33];
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            inlet.setInventorySlotContents(0, plate.copy());
            north.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(0, GTUtility.copyAmount(3, copper));
            FabricationPair first = FabricationPair.bind(owner, pos, chest);
            FabricationPlan page = first.openingPreview();
            require(first.confirm(page.stock.topUp(page, 2, 3)) && count(chest, null) == 0, "remember common ingots");
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            bag[31] = GTUtility.copyAmount(2, copper);
            FabricationPair shortBag = FabricationPair.bind(owner, pos, chest);
            require(shortBag.openingPreview() == null, "common list only");
            MaterialList list = shortBag.materials();
            require(
                list.shared() && list.total() == 3
                    && list.quantity(0) == 1
                    && list.quantity(1) == 2
                    && list.pocket[0] == 2
                    && list.pocket[1] == 0
                    && list.bring(0) == 1
                    && !list.deposit
                    && !shortBag.deposit(list)
                    && bag[31].stackSize == 2,
                "two ingots cannot fund three");
            list.write(buf);
            MaterialList decoded = MaterialList.read(buf, owner.dimension);
            require(decoded != null && decoded.shared() && decoded.bring(0) == 1, "common snapshot");
            buf.setShort(buf.writerIndex() - 3, 2);
            buf.readerIndex(0);
            require(MaterialList.read(buf, owner.dimension) == null, "duplicate pocket");
            // Even if each individual lane fits, one physical stack cannot carry 65 ingots.
            list.stock.required[0] = 64;
            require(list.exceedsStack() && list.total() == 65, "joint slot limit");
            list.stock.required[0] = 2;
            bag[33] = GTUtility.copyAmount(3, copper);
            for (int test = 0; test < 6; test++) {
                if (test == 2) north.setInventorySlotContents(0, GTUtility.copyAmount(1, plate));
                if (test == 3) north.setInventorySlotContents(0, GTUtility.copyAmount(4, wires));
                FabricationPair empty = FabricationPair.bind(owner, pos, chest);
                require(empty.openingPreview() == null && empty.materials().deposit, "common offer " + test);
                MaterialList offered = empty.materials();
                int needed = test == 2 ? 2 : test == 3 ? 1 : 3;
                require(offered.total() == needed && offered.bring(0) == 0, "covered products " + test);
                if (test == 0) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 1) bag[33].stackSize--;
                if (test >= 2 && test <= 4) north.setInventorySlotContents(0, GTUtility.copyAmount(2, wires));
                require(empty.deposit(offered) == (test == 5) && !empty.deposit(offered), "common recheck " + test);
                require(
                    bend.getStackInSlot(bend.getInputSlot()) == null
                        && draw.getStackInSlot(draw.getInputSlot()) == null,
                    "no implicit load");
                bender.setOwnerUuid(owner.getUniqueID());
                if (test == 1) bag[33].stackSize++;
                north.setInventorySlotContents(0, null);
                if (test < 5) require(
                    count(chest, null) == 0 && bag[31].stackSize == 2 && bag[33].stackSize == 3,
                    "common no debit");
            }
            require(
                bag[31] == null && bag[33].stackSize == 2
                    && count(chest, null) == 3
                    && ItemStack.areItemStacksEqual(chest.getStackInSlot(0), GTUtility.copyAmount(3, copper)),
                "one stack from split bag");
            FabricationPair fresh = FabricationPair.bind(owner, pos, chest);
            page = fresh.openingPreview();
            FabricationPlan load = page.stock.topUp(page, page.previousTotals[0], page.previousTotals[1]);
            require(
                fresh.confirm(load) && !fresh.confirm(load)
                    && count(chest, null) == 0
                    && ItemStack
                        .areItemStacksEqual(bend.getStackInSlot(bend.getInputSlot()), GTUtility.copyAmount(1, copper))
                    && ItemStack
                        .areItemStacksEqual(draw.getStackInSlot(draw.getInputSlot()), GTUtility.copyAmount(2, copper)),
                "common load once");
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            checkRefill(pos, chest, copper, bend, draw, buf);
            checkPickup(pos, chest, copper, plate, wires, bend, draw, buf, false);
            checkPickup(pos, chest, copper, plate, wires, bend, draw, buf, true);
            for (int staged = 0; staged <= 1; staged++) {
                checkExchange(pos, chest, copper, plate, wires, bend, draw, buf, false, staged);
                checkExchange(pos, chest, copper, plate, wires, bend, draw, buf, true, staged);
            }
        } finally {
            buf.release();
            bag[31] = before;
            bag[33] = extra;
            bender.setOwnerUuid(owner.getUniqueID());
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            FabricationPair.clearTotals();
        }
        System.out.println(
            "GTIE PASS: M1ao common material, combined need, limits, split bag, stale, access and separate approval");
    }

    private void checkExchange(Pos pos, TileEntityChest chest, ItemStack copper, ItemStack plate, ItemStack wires,
        MTEBasicMachine bend, MTEBasicMachine draw, PacketBuffer buf, boolean exact, int staged) {
        ItemStack[] bag = owner.inventory.mainInventory;
        ItemStack[] original = bag.clone();
        int raw = exact ? 2 : 3;
        int topUp = raw - staged;
        int slot = staged == 0 ? 0 : 7;
        int wireCount = exact ? 3 : 4;
        try {
            north.setInventorySlotContents(2, GTUtility.copyAmount(1, plate));
            chest.setInventorySlotContents(slot, GTUtility.copyAmount(3 + staged, copper));
            FabricationPair load = FabricationPair.bind(owner, pos, chest);
            FabricationPlan page = load.openingPreview();
            require(load.confirm(page.stock.topUp(page, 3, 3)), "exchange order");
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            north.setInventorySlotContents(2, GTUtility.copyAmount(2, plate));
            north.setInventorySlotContents(5, GTUtility.copyAmount(4, wires));
            // Only moving the small copper stack out of the bag frees a slot for the new plate.
            for (int i = 0; i < bag.length; i++)
                if (i != owner.inventory.currentItem) bag[i] = GTUtility.copyAmount(64, copper);
            bag[31] = GTUtility.copyAmount(64 - wireCount, wires);
            bag[33] = GTUtility.copyAmount(topUp, copper);
            for (int n = 0; n <= 7; n++) {
                FabricationPair pair = FabricationPair.bind(owner, pos, chest);
                FabricationPlan open = pair.openingPreview();
                require(
                    staged == 0 ? open == null : open != null && open.refill != null && open.oneAtATime(),
                    "exchange inlet");
                MaterialList list = pair.materials();
                BatchPickup choice = list.choice(exact);
                require(
                    !choice.ready && choice.exchange != null
                        && !list.deposit
                        && list.staged() == staged
                        && choice.exchange.refill.transferCount() == topUp
                        && list.canTransfer()
                        && choice.exchange.refill.total() == raw
                        && list.choice(!exact).exchange == null,
                    "exchange only in freed slot");
                if (n == 0) {
                    buf.clear();
                    MaterialList decoded;
                    if (open == null) {
                        list.write(buf);
                        decoded = MaterialList.read(buf, owner.dimension);
                    } else {
                        open.write(buf);
                        decoded = FabricationPlan.read(buf, owner.dimension).refill;
                    }
                    require(
                        decoded != null && !decoded.pickup.ready
                            && !decoded.exact.ready
                            && decoded.choice(exact).exchange.refill.total() == raw
                            && decoded.choice(exact).exchange.refill.transferCount() == topUp
                            && decoded.staged() == staged
                            && decoded.choice(!exact).exchange == null,
                        "exchange offer");
                    buf.readerIndex(0);
                    if (open == null) {
                        buf.setByte(1, 8);
                        require(MaterialList.read(buf, owner.dimension) == null, "exchange without pickup");
                    } else {
                        int end = buf.writerIndex();
                        buf.setIndex(0, end - 1);
                        require(FabricationPlan.read(buf, owner.dimension) == null, "short pickup");
                        buf.setIndex(0, end);
                        buf.setShort(end - 5, topUp - 1);
                        require(FabricationPlan.read(buf, owner.dimension) == null, "short exchange funds");
                        buf.readerIndex(0);
                        buf.setShort(end - 5, topUp);
                        buf.setByte(end - 3, 1);
                        require(FabricationPlan.read(buf, owner.dimension) == null, "deposit with pickup payload");
                    }
                    IInventory rejecting = new InventoryBasic("reject copper", true, 27) {

                        @Override
                        public void setInventorySlotContents(int slot, ItemStack stack) {
                            if (stack == null || stack.stackSize == staged) super.setInventorySlotContents(slot, stack);
                        }
                    };
                    if (staged > 0) rejecting.setInventorySlotContents(slot, GTUtility.copyAmount(staged, copper));
                    BatchPickup refused = BatchPickup.plan(
                        list,
                        choice.counts,
                        north,
                        SOUTH.ordinal(),
                        owner.inventory,
                        choice.exchange.refill,
                        rejecting);
                    require(
                        refused.ready && !refused.move(refused) && count(rejecting, null) == staged,
                        "exchange rollback");
                }
                if (n == 1) bag[33].stackSize++;
                if (n == 2) north.setOwnerUuid(UUID.randomUUID());
                if (n == 3) north.setInventorySlotContents(5, GTUtility.copyAmount(3, wires));
                if (n == 4) {
                    chest.setInventorySlotContents(slot, null);
                    chest.setInventorySlotContents(15, GTUtility.copyAmount(1, copper));
                }
                if (n == 5) inlet.setInventorySlotContents(0, GTUtility.copyAmount(2, plate));
                boolean ok = n == 0 ? pair.collect(list, exact) : pair.exchange(list, n == 6 ? !exact : exact);
                require(
                    ok == (n == 7) && !pair.exchange(list, exact) && !pair.collect(list, exact),
                    "exchange once " + n);
                require(
                    bend.getStackInSlot(bend.getInputSlot()) == null
                        && draw.getStackInSlot(draw.getInputSlot()) == null,
                    "exchange never loads");
                if (n == 7) break;
                require(
                    count(north, plate) == 2 && count(north, wires) == (n == 3 ? 3 : 4)
                        && count(chest, null) == (n == 4 ? 1 : staged)
                        && bag[31].stackSize == 64 - wireCount
                        && ItemStack
                            .areItemStacksEqual(bag[33], GTUtility.copyAmount(topUp + (n == 1 ? 1 : 0), copper)),
                    "exchange no partial writes " + n);
                if (n == 1) bag[33].stackSize--;
                north.setOwnerUuid(owner.getUniqueID());
                if (n == 3) north.setInventorySlotContents(5, GTUtility.copyAmount(4, wires));
                if (n == 4) {
                    chest.setInventorySlotContents(15, null);
                    if (staged > 0) chest.setInventorySlotContents(slot, GTUtility.copyAmount(staged, copper));
                }
                if (n == 5) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plate));
            }
            require(
                count(north, plate) == 1 && count(north, wires) == 4 - wireCount
                    && count(inlet, plate) == 1
                    && ItemStack.areItemStacksEqual(bag[31], GTUtility.copyAmount(64, wires))
                    && ItemStack.areItemStacksEqual(bag[33], GTUtility.copyAmount(1, plate))
                    && count(chest, copper) == raw
                    && count(chest, null) == raw
                    && chest.getStackInSlot(slot).stackSize == raw
                    && bag[9].stackSize == 64,
                "exchange conserved");
            FabricationPair fresh = FabricationPair.bind(owner, pos, chest);
            page = fresh.openingPreview();
            FabricationPlan quote = page.stock.topUp(page, page.previousTotals[0], page.previousTotals[1]);
            require(
                quote != null && quote.inputs() == raw
                    && fresh.confirm(quote)
                    && !fresh.confirm(quote)
                    && count(chest, null) == 0
                    && bend.getStackInSlot(bend.getInputSlot()).stackSize == 1
                    && draw.getStackInSlot(draw.getInputSlot()).stackSize == raw - 1,
                "exchange separate load");
        } finally {
            System.arraycopy(original, 0, bag, 0, bag.length);
            north.setOwnerUuid(owner.getUniqueID());
            north.setInventorySlotContents(2, null);
            north.setInventorySlotContents(5, null);
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
        }
        System.out.println(
            (staged == 0 ? "GTIE PASS: M1as exchange " : "GTIE PASS: M1au exchange 1 plus ") + topUp
                + " ingots, full bag, stock, rights, rollback, packet, replay, separate load");
    }

    private void checkPickup(Pos pos, TileEntityChest chest, ItemStack copper, ItemStack plate, ItemStack wires,
        MTEBasicMachine bend, MTEBasicMachine draw, PacketBuffer buf, boolean exact) {
        ItemStack[] bag = owner.inventory.mainInventory;
        ItemStack[] original = bag.clone();
        bend.setInventorySlotContents(bend.getInputSlot(), null);
        draw.setInventorySlotContents(draw.getInputSlot(), null);
        try {
            // Begin with one plate at each location. The last order should only return the additional plate.
            north.setInventorySlotContents(2, GTUtility.copyAmount(1, plate));
            chest.setInventorySlotContents(0, GTUtility.copyAmount(3, copper));
            FabricationPair load = FabricationPair.bind(owner, pos, chest);
            FabricationPlan page = load.openingPreview();
            require(load.confirm(page.stock.topUp(page, 3, 3)), "pickup order");
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            north.setInventorySlotContents(2, GTUtility.copyAmount(2, plate));
            north.setInventorySlotContents(5, GTUtility.copyAmount(2, wires));
            FabricationPair waiting = FabricationPair.bind(owner, pos, chest);
            require(waiting.openingPreview() == null && waiting.materials().pickup == null, "no forecast pickup");
            north.setInventorySlotContents(6, GTUtility.copyAmount(2, wires));
            for (int j = 0; j < bag.length; j++)
                if (j != owner.inventory.currentItem) bag[j] = GTUtility.copyAmount(64, copper);
            bag[9] = null;
            for (int n = 0; n <= 7; n++) {
                boolean limited = exact && n == 7;
                bag[10] = n == 0 || limited ? GTUtility.copyAmount(64, copper) : null;
                bag[31] = GTUtility.copyAmount(limited ? 61 : 62, wires);
                FabricationPair pair = FabricationPair.bind(owner, pos, chest);
                require(pair.openingPreview() == null, "empty pickup inlet");
                MaterialList list = pair.materials();
                require(
                    list.pickup != null && list.pickup.ready == (n != 0 && !limited)
                        && list.pickup.total() == 5
                        && !list.deposit
                        && list.exact != null
                        && list.exact.ready == (n != 0)
                        && list.exact.total() == 4,
                    "pickup capacity " + n);
                if (limited) {
                    buf.clear();
                    list.write(buf);
                    MaterialList received = MaterialList.read(buf, owner.dimension);
                    require(
                        !received.pickup.ready && received.exact.ready && received.exact.counts[1] == 3,
                        "only exact fits");
                }
                if (n == 1) {
                    buf.clear();
                    list.write(buf);
                    int end = buf.writerIndex();
                    MaterialList decoded = MaterialList.read(buf, owner.dimension);
                    require(
                        decoded != null && decoded.pickup.ready
                            && decoded.pickup.counts[0] == 1
                            && decoded.pickup.counts[1] == 4,
                        "pickup offer");
                    buf.setIndex(0, end - 1);
                    require(MaterialList.read(buf, owner.dimension) == null, "truncated pickup");
                    buf.setIndex(0, end);
                    buf.setByte(end - 1, 6);
                    require(MaterialList.read(buf, owner.dimension) == null, "inflated pickup");
                    buf.readerIndex(0);
                    buf.setByte(end - 1, 3);
                    require(MaterialList.read(buf, owner.dimension) == null, "fractional cycle");
                    IInventory rejecting = new InventoryBasic("test", true, 36) {

                        @Override
                        public void setInventorySlotContents(int slot, ItemStack stack) {
                            if (slot != 10 || stack == null) super.setInventorySlotContents(slot, stack);
                        }
                    };
                    BatchPickup rollback = BatchPickup
                        .plan(list, list.pickup.counts, north, SOUTH.ordinal(), rejecting);
                    require(
                        rollback.ready && !rollback.move(rollback)
                            && count(rejecting, null) == 0
                            && count(north, plate) == 2
                            && count(north, wires) == 4,
                        "pickup rollback");
                    bag[10] = GTUtility.copyAmount(1, copper);
                }
                if (n == 2) {
                    north.setInventorySlotContents(7, north.getStackInSlot(6));
                    north.setInventorySlotContents(6, null);
                }
                if (n == 3) north.setOwnerUuid(UUID.randomUUID());
                if (n == 4) inlet.setInventorySlotContents(0, GTUtility.copyAmount(2, plate));
                if (n == 5) bag[31] = GTUtility.copyAmount(63, wires);
                boolean ok = n == 6 ? pair.deposit(list) : pair.collect(list, exact);
                require(ok == (n == 7) && !pair.collect(list, !exact), "pickup once " + n);
                north.setOwnerUuid(owner.getUniqueID());
                if (n == 2) {
                    north.setInventorySlotContents(6, north.getStackInSlot(7));
                    north.setInventorySlotContents(7, null);
                }
                if (n == 4) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plate));
                if (n < 7) require(
                    count(north, plate) == 2 && count(north, wires) == 4
                        && bag[9] == null
                        && bag[31].stackSize == (n == 5 ? 63 : 62)
                        && (n == 0 || n == 1 || bag[10] == null),
                    "pickup refusal " + n);
            }
            require(
                count(north, plate) == 1 && count(north, wires) == (exact ? 1 : 0)
                    && count(inlet, plate) == 1
                    && bag[31].stackSize == 64
                    && ItemStack.areItemStacksEqual(bag[9], GTUtility.copyAmount(1, plate))
                    && ItemStack.areItemStacksEqual(
                        bag[10],
                        exact ? GTUtility.copyAmount(64, copper) : GTUtility.copyAmount(2, wires)),
                "pickup conserved");
            north.setInventorySlotContents(6, null);
            north.setInventorySlotContents(2, GTUtility.copyAmount(2, plate));
            north.setInventorySlotContents(5, GTUtility.copyAmount(4, wires));
            FabricationPair replay = FabricationPair.bind(owner, pos, chest);
            require(replay.openingPreview() == null && replay.materials().pickup == null, "one receipt per batch");
        } finally {
            System.arraycopy(original, 0, bag, 0, bag.length);
            north.setOwnerUuid(owner.getUniqueID());
            for (int slot : new int[] { 2, 5, 6, 7 }) north.setInventorySlotContents(slot, null);
        }
        System.out.println(
            exact ? "GTIE PASS: M1ar exact pickup, surplus remains, restricted room, packet and replay"
                : "GTIE PASS: M1aq pickup, prior stock, split, capacity, rollback, stale, access, packet and replay");
    }

    private void checkRefill(Pos pos, TileEntityChest chest, ItemStack copper, MTEBasicMachine bend,
        MTEBasicMachine draw, PacketBuffer buf) {
        ItemStack[] bag = owner.inventory.mainInventory;
        for (int n = 0; n <= 5; n++) {
            chest.setInventorySlotContents(7, GTUtility.copyAmount(1, copper));
            bag[33] = GTUtility.copyAmount(n == 0 ? 1 : 2, copper);
            FabricationPair part = FabricationPair.bind(owner, pos, chest);
            FabricationPlan page = part.openingPreview();
            MaterialList list = page.refill;
            require(
                page.oneAtATime() && list != null
                    && list.staged() == 1
                    && list.transferCount() == 2
                    && list.deposit == (n != 0)
                    && list.bring(0) == (n == 0 ? 1 : 0)
                    && page.stock.topUp(page, 2, 3) == null
                    && page.stock.topUp(page, 1, 2)
                        .inputs() == 1,
                "refill or edit " + n);
            if (n == 1) {
                buf.clear();
                page.write(buf);
                FabricationPlan decoded = FabricationPlan.read(buf, owner.dimension);
                require(
                    decoded != null && decoded.refill.deposit
                        && decoded.refill.staged() == 1
                        && decoded.refill.transferCount() == 2
                        && decoded.refill.pocket[0] == 2,
                    "refill message");
                int length = buf.writerIndex();
                buf.setIndex(0, length - 1);
                require(FabricationPlan.read(buf, owner.dimension) == null, "short refill");
                buf.setIndex(0, length);
                buf.setShort(length - 3, 1);
                require(FabricationPlan.read(buf, owner.dimension) == null, "incomplete refill marked ready");
                buf.readerIndex(0);
                buf.setShort(length - 3, 2);
                buf.setByte(length - 1, 2);
                require(FabricationPlan.read(buf, owner.dimension) == null, "unknown refill flag");
                chest.setInventorySlotContents(7, GTUtility.copyAmount(2, copper));
            }
            if (n == 2) {
                chest.setInventorySlotContents(8, chest.getStackInSlot(7));
                chest.setInventorySlotContents(7, null);
            }
            if (n == 3) chest.setInventorySlotContents(
                8,
                FabricationSmoke.input(0)
                    .copy());
            if (n == 4) bender.setOwnerUuid(UUID.randomUUID());
            require(part.deposit(list) == (n == 5) && !part.deposit(list), "refill once " + n);
            require(
                count(chest, copper) == (n == 5 ? 3 : n == 1 ? 2 : 1)
                    && (n == 5 ? bag[33] == null && chest.getStackInSlot(7).stackSize == 3
                        : bag[33].stackSize == (n == 0 ? 1 : 2))
                    && bend.getStackInSlot(bend.getInputSlot()) == null
                    && draw.getStackInSlot(draw.getInputSlot()) == null,
                "refill balance " + n);
            bender.setOwnerUuid(owner.getUniqueID());
            chest.setInventorySlotContents(8, null);
        }
        FabricationPair fresh = FabricationPair.bind(owner, pos, chest);
        FabricationPlan page = fresh.openingPreview();
        require(
            page.refill == null && fresh.confirm(page.stock.topUp(page, 2, 3)) && count(chest, null) == 0,
            "fresh approval after refill");
        System.out
            .println("GTIE PASS: M1ap refill, one plus two, existing slot, edit, stale, rights, packet and replay");
    }

    private void checkDeferred(Pos pos, TileEntityChest chest, ItemStack copper, ItemStack steel, ItemStack[] bag,
        int left, int empty, PacketBuffer buf) {
        FabricationPair pickup = FabricationPair.bind(owner, pos, chest);
        pickup.openingPreview();
        MaterialList offer = pickup.materials();
        require(
            pickup.collect(offer, false) && !pickup.exchange(offer, false)
                && count(north, null) == 0
                && count(chest, copper) == left
                && count(chest, steel) == (left == 0 ? 1 : 0),
            "withdraw only");
        int supply = left == 0 ? 33 : 31;
        ItemStack payment = bag[supply];
        for (int n = 0; n <= 5; n++) {
            bag[supply] = n == 0 ? null : payment.copy();
            FabricationPair source = FabricationPair.bind(owner, pos, chest);
            FabricationPlan page = source.openingPreview();
            MaterialList bill = source.materials();
            require(
                bill != null && bill.pickup == null
                    && bill.deposit == (n > 0)
                    && bill.toDeposit(0) == (left == 0 ? 0 : 1)
                    && bill.toDeposit(1) == 2 - left,
                "deferred amounts");
            buf.clear();
            if (page == null) bill.write(buf);
            else page.write(buf);
            MaterialList decoded = page == null ? MaterialList.read(buf, owner.dimension)
                : FabricationPlan.read(buf, owner.dimension).refill;
            require(
                decoded.pickup == null && decoded.deposit == (n > 0)
                    && decoded.bring(left == 0 ? 1 : 0) == (n == 0 ? payment.stackSize : 0)
                    && decoded.staged(1) == left,
                "deferred display");
            if (n == 1) bender.setOwnerUuid(UUID.randomUUID());
            if (n == 2) chest.setInventorySlotContents(empty, GTUtility.copyAmount(1, steel));
            if (n == 3) bag[supply].stackSize++;
            if (n == 4) north.setInventorySlotContents(5, GTUtility.copyAmount(1, FabricationSmoke.input(1)));
            require(source.deposit(bill) == (n == 5) && !source.deposit(bill), "deposit once " + n);
            if (n == 5) break;
            require(
                count(chest, copper) == left && count(chest, steel) == (left == 0 ? 1 : 0) + (n == 2 ? 1 : 0)
                    && count(owner.inventory, copper)
                        == (left == 0 && n == 0 ? 0 : 2 - left + (left == 0 && n == 3 ? 1 : 0))
                    && count(owner.inventory, steel) == (left == 0 || n == 0 ? 0 : n == 3 ? 2 : 1),
                "deferred rejection");
            bender.setOwnerUuid(owner.getUniqueID());
            chest.setInventorySlotContents(empty, null);
            north.setInventorySlotContents(5, null);
        }
    }

    private void checkLiveStock(Pos pos, TileEntityChest chest, ItemStack plate, ItemStack wires, PacketBuffer buf) {
        FabricationPair source = FabricationPair.bind(owner, pos, chest);
        SectionStatus.Snapshot active = source.status(owner);
        require(
            !active.idle() && active.totals.stock.missing(0) == 1 && active.totals.stock.missing(1) == 3,
            "loaded inputs are not held products");
        try {
            north.setInventorySlotContents(5, GTUtility.copyAmount(2, wires));
            SectionStatus.Snapshot partial = source.status(owner);
            require(partial.totals.stock.missing(1) == 1, "partly filled buffer");
            buf.clear();
            partial.write(buf);
            int size = buf.writerIndex();
            SectionStatus.Snapshot decoded = SectionStatus.Snapshot.read(buf, owner.dimension);
            require(
                decoded.totals.stock.same(partial.totals.stock) && decoded.totals.products[0].isItemEqual(plate)
                    && decoded.totals.products[1].isItemEqual(wires),
                "live targets and products");
            buf.setIndex(0, size - 1);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "cut off totals");
            buf.setIndex(0, size);
            buf.setShort(size - 3, 65535);
            require(SectionStatus.Snapshot.read(buf, owner.dimension) == null, "oversized buffer");
            bender.setOwnerUuid(UUID.randomUUID());
            SectionStatus.Snapshot denied = source.status(owner);
            require(denied != null && denied.totals == null, "hide remote stock on denial");
            bender.setOwnerUuid(owner.getUniqueID());
            north.setInventorySlotContents(0, GTUtility.copyAmount(1, plate));
            north.setInventorySlotContents(5, GTUtility.copyAmount(4, wires));
            SupplyPlan result = source.status(owner).totals.stock;
            require(
                result.missing(0) == 0 && result.missing(1) == 0
                    && result.held[0] == 1
                    && result.buffered[0] == 1
                    && result.buffered[1] == 4
                    && result.required[1] == 3
                    && count(inlet, null) == 1
                    && count(north, null) == 5,
                "actual stock and extra wire, no transfer");
        } finally {
            bender.setOwnerUuid(owner.getUniqueID());
            north.setInventorySlotContents(0, null);
            north.setInventorySlotContents(5, null);
            buf.clear();
        }
        System.out.println("GTIE PASS: M1az live targets, partial, denied, restored, surplus and no movement");
    }

    private void checkDepleted(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack copper, ItemStack wires, int left, boolean later) {
        ItemStack steel = FabricationSmoke.input(0), plate = FabricationSmoke.output(0);
        ItemStack[] bag = owner.inventory.mainInventory;
        ItemStack[] before = bag.clone();
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        // 0 leaves one steel, 1 leaves one copper, 2 also has a usable manual copper split.
        int remaining = left == 0 ? 3 : 8, empty = left == 0 ? 8 : 3;
        int addSteel = left == 0 ? 0 : 1, addCopper = 2 - left;
        try {
            for (int i = 0; i < bag.length; i++) if (i != owner.inventory.currentItem) bag[i] = null;
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plate));
            north.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(3, GTUtility.copyAmount(2 - addSteel, steel));
            chest.setInventorySlotContents(8, GTUtility.copyAmount(2 + left, copper));
            FabricationPair first = FabricationPair.bind(owner, pos, chest);
            FabricationPlan initial = first.openingPreview();
            require(
                first.confirm(initial.stock.topUp(initial, 2, 3)) && count(chest, copper) == left
                    && count(chest, steel) == 1 - addSteel
                    && chest.getStackInSlot(empty) == null,
                "one feed exhausted");
            if (!later && left == 0) checkLiveStock(pos, chest, plate, wires, buf);
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            north.setInventorySlotContents(0, GTUtility.copyAmount(1, plate));
            north.setInventorySlotContents(5, GTUtility.copyAmount(4, wires));
            ItemStack reserve = chest.getStackInSlot(remaining)
                .copy();
            if (addSteel > 0) bag[31] = GTUtility.copyAmount(addSteel, steel);
            if (addCopper > 0) bag[33] = GTUtility.copyAmount(addCopper, copper);
            if (later) checkDeferred(pos, chest, copper, steel, bag, left, empty, buf);
            else for (int n = 0; n <= 4; n++) {
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                MaterialList list = source.materials();
                require(
                    list != null && list.pickup.exchange != null
                        && list.exact.exchange != null
                        && list.oneFeedLeft()
                        && !list.deposit,
                    "missing feed offer " + left);
                if (left == 2) require(
                    page != null && page.shared() && page.refill == list && page.select(1, 1) != null,
                    "keep manual copper split");
                if (n == 0) {
                    buf.clear();
                    if (page == null) list.write(buf);
                    else page.write(buf);
                    MaterialList decoded = page == null ? MaterialList.read(buf, owner.dimension)
                        : FabricationPlan.read(buf, owner.dimension).refill;
                    require(
                        decoded.staged(0) == 1 - addSteel && decoded.staged(1) == left
                            && decoded.pickup.exchange.refill.toDeposit(0) == addSteel
                            && decoded.pickup.exchange.refill.toDeposit(1) == addCopper
                            && decoded.exact.exchange.refill.toDeposit(1) == Math.max(0, addCopper - 1),
                        "missing input display");
                    int size = buf.writerIndex();
                    buf.setIndex(0, size - 1);
                    require(
                        (page == null ? MaterialList.read(buf, owner.dimension)
                            : FabricationPlan.read(buf, owner.dimension)) == null,
                        "truncated mixed pickup");
                    buf.setIndex(0, size);
                    buf.setShort(size - 4, 257);
                    require(
                        (page == null ? MaterialList.read(buf, owner.dimension)
                            : FabricationPlan.read(buf, owner.dimension)) == null,
                        "invalid second reserve");
                    IInventory blocked = new InventoryBasic("reject missing input", true, 27) {

                        @Override
                        public void setInventorySlotContents(int slot, ItemStack stack) {
                            if (slot != empty || stack == null) super.setInventorySlotContents(slot, stack);
                        }
                    };
                    blocked.setInventorySlotContents(remaining, reserve.copy());
                    BatchPickup refused = BatchPickup.plan(
                        list,
                        list.pickup.counts,
                        north,
                        SOUTH.ordinal(),
                        owner.inventory,
                        list.pickup.exchange.refill,
                        blocked);
                    require(
                        refused.ready && !refused.move(refused)
                            && count(blocked, null) == reserve.stackSize
                            && ItemStack.areItemStacksEqual(blocked.getStackInSlot(remaining), reserve),
                        "missing input rollback");
                    bender.setOwnerUuid(UUID.randomUUID());
                }
                if (n == 1) chest.setInventorySlotContents(empty, GTUtility.copyAmount(1, steel));
                if (n == 2) {
                    chest.setInventorySlotContents(remaining, null);
                    chest.setInventorySlotContents(12, reserve.copy());
                }
                if (n == 3) bag[35] = GTUtility.copyAmount(1, copper);
                require(
                    source.exchange(list, false) == (n == 4) && !source.exchange(list, false)
                        && !source.collect(list, false),
                    "exchange once " + n);
                if (n == 4) break;
                require(
                    count(north, plate) == 1 && count(north, wires) == 4
                        && count(chest, null) == reserve.stackSize + (n == 1 ? 1 : 0)
                        && count(owner.inventory, steel) == addSteel
                        && count(owner.inventory, copper) == addCopper + (n == 3 ? 1 : 0)
                        && count(owner.inventory, plate) == 0
                        && count(owner.inventory, wires) == 0,
                    "no debit on failure");
                bender.setOwnerUuid(owner.getUniqueID());
                chest.setInventorySlotContents(remaining, reserve.copy());
                chest.setInventorySlotContents(empty, null);
                chest.setInventorySlotContents(12, null);
                bag[35] = null;
            }
            require(
                ItemStack.areItemStacksEqual(chest.getStackInSlot(3), GTUtility.copyAmount(1, steel))
                    && ItemStack.areItemStacksEqual(chest.getStackInSlot(8), GTUtility.copyAmount(2, copper))
                    && count(north, null) == 0
                    && count(owner.inventory, wires) == 4
                    && count(owner.inventory, plate) == 1
                    && bag[31] == null
                    && bag[33] == null
                    && bend.getStackInSlot(bend.getInputSlot()) == null
                    && draw.getStackInSlot(draw.getInputSlot()) == null,
                "original order and no implicit load");
            FabricationPair fresh = FabricationPair.bind(owner, pos, chest);
            FabricationPlan next = fresh.openingPreview();
            require(
                next.previousTotals[0] == 2 && next.previousTotals[1] == 3
                    && fresh.confirm(next.stock.topUp(next, 2, 3))
                    && count(chest, null) == 0
                    && bend.getStackInSlot(bend.getInputSlot())
                        .isItemEqual(steel)
                    && draw.getStackInSlot(draw.getInputSlot())
                        .isItemEqual(copper),
                "explicit repeat after depletion");
        } finally {
            buf.release();
            bender.setOwnerUuid(owner.getUniqueID());
            System.arraycopy(before, 0, bag, 0, bag.length);
            for (int slot : new int[] { 3, 8, 12 }) chest.setInventorySlotContents(slot, null);
            north.setInventorySlotContents(0, null);
            north.setInventorySlotContents(5, null);
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            FabricationPair.clearTotals();
        }
        if (later) System.out
            .println("GTIE PASS: M1ax deferred, copper left " + left + ", pickup, denial, stale, deposit, reload");
        else System.out
            .println("GTIE PASS: M1aw depleted, copper left " + left + ", rollback, rights, stale, packet, reload");
    }

    private void checkMixedExchange(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack copper, ItemStack wires) {
        ItemStack steel = FabricationSmoke.input(0), plate = FabricationSmoke.output(0);
        ItemStack[] bag = owner.inventory.mainInventory;
        ItemStack[] original = bag.clone();
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int i = 0; i < bag.length; i++) if (i != owner.inventory.currentItem) bag[i] = null;
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plate));
            north.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(3, GTUtility.copyAmount(3, steel));
            chest.setInventorySlotContents(8, GTUtility.copyAmount(3, copper));
            FabricationPair first = FabricationPair.bind(owner, pos, chest);
            FabricationPlan page = first.openingPreview();
            require(
                first.confirm(page.stock.topUp(page, 2, 3)) && count(chest, steel) == 2 && count(chest, copper) == 1,
                "mixed reserves after load");
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            north.setInventorySlotContents(0, GTUtility.copyAmount(1, plate));
            north.setInventorySlotContents(5, GTUtility.copyAmount(4, wires));
            bag[31] = GTUtility.copyAmount(2, steel);
            for (int n = 0; n < 5; n++) {
                if (n > 0) bag[33] = GTUtility.copyAmount(1, copper);
                FabricationPair pair = FabricationPair.bind(owner, pos, chest);
                page = pair.openingPreview();
                MaterialList list = page.refill;
                require(list != null && list.pickup != null && list.exact != null && !list.deposit, "mixed pickup");
                buf.clear();
                page.write(buf);
                MaterialList decoded = FabricationPlan.read(buf, owner.dimension).refill;
                MaterialList next = decoded.projection(decoded.pickup.counts);
                require(
                    decoded.staged(0) == 2 && decoded.staged(1) == 1
                        && next.transferCount() == 1
                        && next.toDeposit(0) == 0
                        && next.toDeposit(1) == 1
                        && next.bring(1) == (n == 0 ? 1 : 0)
                        && (decoded.pickup.exchange == null) == (n == 0)
                        && decoded.exact.exchange == null
                        && decoded.projection(decoded.exact.counts)
                            .transferCount() == 0,
                    "steel never pays for copper");
                if (n == 1) chest.setInventorySlotContents(3, GTUtility.copyAmount(1, steel));
                if (n == 2) chest.setInventorySlotContents(8, GTUtility.copyAmount(1, steel));
                if (n == 3) chest.setInventorySlotContents(9, GTUtility.copyAmount(1, copper));
                require(pair.exchange(list, false) == (n == 4) && !pair.exchange(list, false), "mixed exchange " + n);
                if (n == 4) break;
                require(
                    count(north, plate) == 1 && count(north, wires) == 4
                        && bag[31].stackSize == 2
                        && (n == 0 ? bag[33] == null : bag[33].stackSize == 1)
                        && count(chest, copper) == (n == 2 ? 0 : n == 3 ? 2 : 1)
                        && count(chest, steel) == (n == 1 ? 1 : n == 2 ? 3 : 2),
                    "mixed denial preserves balances");
                chest.setInventorySlotContents(3, GTUtility.copyAmount(2, steel));
                chest.setInventorySlotContents(8, GTUtility.copyAmount(1, copper));
                chest.setInventorySlotContents(9, null);
            }
            require(
                count(chest, steel) == 2 && count(chest, copper) == 2
                    && chest.getStackInSlot(8).stackSize == 2
                    && bag[31].stackSize == 2
                    && bag[33] == null
                    && count(owner.inventory, plate) == 1
                    && count(owner.inventory, wires) == 4
                    && count(north, plate) == 0
                    && count(north, wires) == 0
                    && bend.getStackInSlot(bend.getInputSlot()) == null
                    && draw.getStackInSlot(draw.getInputSlot()) == null,
                "only copper deposited");
            FabricationPair fresh = FabricationPair.bind(owner, pos, chest);
            page = fresh.openingPreview();
            require(
                fresh.confirm(page.stock.topUp(page, 2, 3)) && count(chest, steel) == 1
                    && count(chest, copper) == 0
                    && bend.getStackInSlot(bend.getInputSlot()).stackSize == 1
                    && draw.getStackInSlot(draw.getInputSlot()).stackSize == 2,
                "mixed repeat preserves surplus steel");
        } finally {
            buf.release();
            System.arraycopy(original, 0, bag, 0, bag.length);
            for (int slot : new int[] { 3, 8, 9 }) chest.setInventorySlotContents(slot, null);
            north.setInventorySlotContents(0, null);
            north.setInventorySlotContents(5, null);
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            FabricationPair.clearTotals();
        }
        System.out.println("GTIE PASS: M1av mixed reserves, single copper, extra steel, stale, packet, repeat");
    }

    private void checkRemaining(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack copper, ItemStack wires, NBTTagCompound root, NBTTagCompound preset) {
        ItemStack steel = FabricationSmoke.input(0), plates = FabricationSmoke.output(0);
        ItemStack selector = bend.getStackInSlot(bend.getCircuitSlot());
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            north.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(0, GTUtility.copyAmount(1, steel));
            chest.setInventorySlotContents(1, GTUtility.copyAmount(6, copper));
            FabricationPair first = FabricationPair.bind(owner, pos, chest);
            FabricationPlan base = first.openingPreview();
            require(
                first.confirm(base.stock.topUp(base, 2, 3)) && count(chest, copper) == 4 && count(chest, steel) == 0,
                "remember two inputs");
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            for (int test = 0; test <= 10; test++) {
                boolean press = test == 10;
                ItemStack raw = GTUtility.copyAmount(press ? 1 : 4, press ? steel : copper);
                chest.setInventorySlotContents(1, raw.copy());
                inlet.setInventorySlotContents(0, test == 8 ? null : GTUtility.copyAmount(1, plates));
                north.setInventorySlotContents(
                    0,
                    press ? GTUtility.copyAmount(4, wires) : GTUtility.copyAmount(test == 8 ? 2 : 1, plates));
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                require(
                    page != null && page.recalled
                        && page.single == (press ? 0 : 1)
                        && page.supply.product(page, 0)
                            .isItemEqual(plates)
                        && page.supply.product(page, 1)
                            .isItemEqual(wires),
                    "keep the covered material " + test);
                buf.clear();
                page.write(buf);
                FabricationPlan decoded = FabricationPlan.read(buf, owner.dimension);
                require(
                    decoded != null && decoded.recalled
                        && decoded.same(page)
                        && decoded.supply.same(page.supply)
                        && (press || decoded.regular != null && decoded.regular.shared()),
                    "repeat display");
                if (test == 0) {
                    buf.setIndex(0, buf.writerIndex() - 1);
                    require(FabricationPlan.read(buf, owner.dimension) == null, "truncated repeat choice");
                    buf.clear();
                    buf.writeLong(32);
                    require(FabricationUI.Command.read(page, 5, 33, buf) == null, "stale revision");
                    buf.clear();
                    buf.writeLong(33)
                        .writeByte(1);
                    require(FabricationUI.Command.read(page, 5, 33, buf) == null, "no client lane selection");
                }
                buf.clear();
                buf.writeLong(33);
                FabricationPlan order = FabricationUI.Command.read(page, 5, 33, buf).order;
                require(order.inputs() == (press ? 1 : 2) && order.single == page.single, "exact repeat");
                if (test == 0) inlet.setInventorySlotContents(0, null);
                if (test == 1) north.setInventorySlotContents(0, plates.copy());
                if (test == 2) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 3) bend.setInventorySlotContents(bend.getCircuitSlot(), GTUtility.getIntegratedCircuit(2));
                if (test == 4) root.setTag(FabricationPreset.KEY, preset.copy());
                if (test == 5) chest.setInventorySlotContents(0, steel.copy());
                if (test == 6) chest.setInventorySlotContents(1, GTUtility.copyAmount(3, copper));
                if (test == 7) order = page.select(0, 1);
                if (test == 8) {
                    require(decoded.regular.stock != null, "ordinary targets still available");
                    buf.clear();
                    buf.writeLong(33)
                        .writeByte(1)
                        .writeByte(1);
                    order = FabricationUI.Command.read(page, 1, 33, buf).order;
                    require(order.shared(), "manual choice");
                }
                boolean ok = test >= 8;
                require(source.confirm(order) == ok && !source.confirm(order), "remaining recheck " + test);
                require(
                    count(chest, raw) == (press ? 0 : ok ? 2 : test == 6 ? 3 : 4)
                        && ItemStack.areItemStacksEqual(
                            bend.getStackInSlot(bend.getInputSlot()),
                            press || test == 8 ? GTUtility.copyAmount(1, raw) : null)
                        && ItemStack.areItemStacksEqual(
                            draw.getStackInSlot(draw.getInputSlot()),
                            ok && !press ? GTUtility.copyAmount(test == 8 ? 1 : 2, raw) : null),
                    "single debit " + test);
                chest.setInventorySlotContents(0, null);
                bend.setInventorySlotContents(bend.getInputSlot(), null);
                draw.setInventorySlotContents(draw.getInputSlot(), null);
                root.removeTag(FabricationPreset.KEY);
                bend.setInventorySlotContents(bend.getCircuitSlot(), selector);
                bender.setOwnerUuid(owner.getUniqueID());
            }
            chest.setInventorySlotContents(1, null);
            checkMaterials(pos, chest, copper, steel, wires, bend, root, preset);
        } finally {
            buf.release();
            FabricationPair.clearTotals();
            chest.setInventorySlotContents(1, null);
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            bend.setInventorySlotContents(bend.getCircuitSlot(), selector);
            bender.setOwnerUuid(owner.getUniqueID());
        }
        System.out.println("GTIE PASS: M1al remaining steel or copper, recheck, preset, manual, rights and replay");
    }

    private void checkMaterials(Pos pos, TileEntityChest chest, ItemStack copper, ItemStack steel, ItemStack wires,
        MTEBasicMachine bend, NBTTagCompound root, NBTTagCompound preset) {
        ItemStack selector = bend.getStackInSlot(bend.getCircuitSlot());
        ItemStack[] inventory = owner.inventory.mainInventory;
        ItemStack before = inventory[31], prior = inventory[32];
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            north.setInventorySlotContents(0, null);
            inventory[31] = GTUtility.copyAmount(1, copper);
            inventory[32] = GTUtility.copyAmount(2, copper);
            inventory[32].setStackDisplayName("ignored");
            FabricationPair empty = FabricationPair.bind(owner, pos, chest);
            require(empty.openingPreview() == null && empty.canViewMaterials(owner), "materials without a load");
            MaterialList list = empty.materials();
            require(
                list.quantity(0) == 1 && list.quantity(1) == 2
                    && list.pocket[1] == 1
                    && list.bring(1) == 1
                    && list.stock.held[0] == 1
                    && list.stock.missing(1) == 3
                    && list.energy(0) == 5376
                    && list.energy(1) == 3200,
                "materials counts");
            list.write(buf);
            int length = buf.writerIndex();
            MaterialList decoded = MaterialList.read(buf, owner.dimension);
            require(
                decoded != null && decoded.quantity(1) == 2
                    && decoded.bring(1) == 1
                    && decoded.stock.missing(0) == 1
                    && decoded.energy(1) == 3200,
                "materials display");
            for (int n = 0; n < length; n++) {
                buf.setIndex(0, n);
                require(MaterialList.read(buf, owner.dimension) == null, "truncated materials");
            }
            buf.setIndex(0, length);
            buf.writeByte(1);
            require(MaterialList.read(buf, owner.dimension) == null, "trailing materials");
            buf.setIndex(0, length);
            buf.setByte(length - 1, 65);
            require(MaterialList.read(buf, owner.dimension) == null, "materials goal limit");
            bender.setOwnerUuid(UUID.randomUUID());
            require(!empty.canViewMaterials(owner), "materials access revoked");
            bender.setOwnerUuid(owner.getUniqueID());
            bend.setInventorySlotContents(bend.getCircuitSlot(), GTUtility.getIntegratedCircuit(2));
            FabricationPair changed = FabricationPair.bind(owner, pos, chest);
            require(changed.openingPreview() == null && changed.materials() == null, "materials changed selector");
            bend.setInventorySlotContents(bend.getCircuitSlot(), selector);
            root.setTag(FabricationPreset.KEY, preset.copy());
            FabricationPair saved = FabricationPair.bind(owner, pos, chest);
            require(saved.openingPreview() == null && saved.materials() == null, "materials preset");
            root.removeTag(FabricationPreset.KEY);
            north.setInventorySlotContents(0, GTUtility.copyAmount(4, wires));
            FabricationPair covered = FabricationPair.bind(owner, pos, chest);
            require(
                covered.openingPreview() == null && covered.materials()
                    .quantity(1) == 0
                    && covered.materials()
                        .energy(1) == 0
                    && covered.materials()
                        .quantity(0) == 1,
                "materials covered");
            north.setInventorySlotContents(0, null);
            checkDeposit(pos, chest, copper, steel, wires, bend);
            chest.setInventorySlotContents(0, GTUtility.copyAmount(1, steel));
            chest.setInventorySlotContents(1, GTUtility.copyAmount(2, copper));
            FabricationPair fresh = FabricationPair.bind(owner, pos, chest);
            FabricationPlan offer = fresh.openingPreview();
            FabricationPlan order = offer.stock.topUp(offer, 2, 3);
            require(
                !empty.confirm(order) && !empty.submit(order, true)
                    && count(chest, null) == 3
                    && inventory[31].stackSize == 1
                    && inventory[32].stackSize == 2,
                "read only after restock");
            require(
                fresh.materials() == null && fresh.confirm(order) && !fresh.confirm(order) && count(chest, null) == 0,
                "fresh approval required");
        } finally {
            buf.release();
            inventory[31] = before;
            inventory[32] = prior;
            chest.setInventorySlotContents(0, null);
            root.removeTag(FabricationPreset.KEY);
        }
        System.out.println(
            "GTIE PASS: M1am materials, rounded needs, bag, covered, packet, selector, rights, fresh approval");
    }

    private void checkDeposit(Pos pos, TileEntityChest chest, ItemStack copper, ItemStack steel, ItemStack wires,
        MTEBasicMachine bend) {
        ItemStack[] bag = owner.inventory.mainInventory;
        ItemStack one = bag[31], extra = bag[33], bars = bag[34];
        ItemStack selector = bend.getStackInSlot(bend.getCircuitSlot());
        try {
            bag[33] = GTUtility.copyAmount(3, copper);
            bag[34] = GTUtility.copyAmount(4, steel);
            for (int n = 0; n <= 6; n++) {
                FabricationPair empty = FabricationPair.bind(owner, pos, chest);
                require(empty.openingPreview() == null && empty.materials().deposit, "deposit offer " + n);
                MaterialList list = empty.materials();
                if (n == 0) {
                    // A rejected second credit must roll back the first and all debited slots.
                    IInventory rejecting = new InventoryBasic("test", true, 2) {

                        @Override
                        public void setInventorySlotContents(int slot, ItemStack stack) {
                            if (slot != 1 || stack == null) super.setInventorySlotContents(slot, stack);
                        }
                    };
                    require(
                        !list.move(owner.inventory, rejecting) && count(rejecting, null) == 0
                            && bag[31].stackSize == 1
                            && bag[33].stackSize == 3
                            && bag[34].stackSize == 4,
                        "deposit rollback");
                    bag[31] = GTUtility.copyAmount(2, copper);
                    bag[33] = GTUtility.copyAmount(2, copper);
                }
                if (n == 1) chest.setInventorySlotContents(5, steel.copy());
                if (n == 2) bender.setOwnerUuid(UUID.randomUUID());
                if (n == 3) north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                if (n == 4) bend.setInventorySlotContents(bend.getCircuitSlot(), GTUtility.getIntegratedCircuit(2));
                if (n == 5) bag[33] = null;
                require(empty.deposit(list) == (n == 6) && !empty.deposit(list), "deposit once " + n);
                require(
                    bag[32].stackSize == 2 && bag[32].hasTagCompound()
                        && bend.getStackInSlot(bend.getInputSlot()) == null,
                    "named reserve and machine unchanged");
                if (n == 6) {
                    require(
                        bag[31] == null && bag[33].stackSize == 2
                            && bag[34].stackSize == 3
                            && count(chest, steel) == 1
                            && count(chest, copper) == 2,
                        "deposit exact split");
                    break;
                }
                require(
                    count(chest, null) == (n == 1 ? steel.stackSize : 0) && bag[31].stackSize == (n == 0 ? 2 : 1)
                        && bag[34].stackSize == 4
                        && (n == 5 ? bag[33] == null : bag[33].stackSize == (n == 0 ? 2 : 3)),
                    "no deposit " + n);
                bag[31] = one;
                bag[33] = GTUtility.copyAmount(3, copper);
                bender.setOwnerUuid(owner.getUniqueID());
                north.setInventorySlotContents(0, null);
                chest.setInventorySlotContents(5, null);
                bend.setInventorySlotContents(bend.getCircuitSlot(), selector);
            }
        } finally {
            bag[31] = one;
            bag[33] = extra;
            bag[34] = bars;
            chest.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(1, null);
            chest.setInventorySlotContents(5, null);
        }
        System.out
            .println("GTIE PASS: M1an deposit, exact split, rollback, stock, access, selectors, stale bag and replay");
    }

    private void checkOneIngot(Pos pos, TileEntityChest chest, ItemStack plate, ItemStack wires, MTEBasicMachine bend,
        MTEBasicMachine draw) {
        ItemStack ingot = GTUtility.copyAmount(1, chest.getStackInSlot(0));
        inlet.setInventorySlotContents(0, plate.copy());
        north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int test = 0; test < 4; test++) {
                chest.setInventorySlotContents(0, ingot.copy());
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                require(source.preview() == null, "ordinary pair still needs two ingots");
                FabricationPlan page = source.openingPreview();
                require(
                    page.oneAtATime() && page.stock != null && page.select(1, 1) == null,
                    "only one cycle affordable");
                buf.clear();
                page.write(buf);
                FabricationPlan decoded = FabricationPlan.read(buf, owner.dimension);
                require(
                    decoded != null && decoded.oneAtATime()
                        && decoded.stock.topUp(decoded, 2, 2) == null
                        && decoded.stock.topUp(decoded, 1, 4) == null,
                    "no partial load");
                for (int id : new int[] { 1, 3, 6 }) {
                    buf.clear();
                    buf.writeLong(12)
                        .writeByte(2)
                        .writeByte(2);
                    require(FabricationUI.Command.read(page, id, 12, buf) == null, "no split or preset");
                }
                boolean wire = test % 2 != 0;
                buf.clear();
                buf.writeLong(12)
                    .writeByte(wire ? 1 : 2)
                    .writeByte(wire ? 3 : 1);
                FabricationPlan order = FabricationUI.Command.read(page, 6, 12, buf).order;
                require(order.single == (wire ? 1 : 0) && order.inputs() == 1, "last ingot");
                if (test == 0) chest.setInventorySlotContents(0, GTUtility.copyAmount(2, ingot));
                if (test == 1) inlet.setInventorySlotContents(0, null);
                boolean ok = test >= 2;
                require(source.confirm(order) == ok && !source.confirm(order), "stale or repeated last ingot");
                require(
                    count(chest, ingot) == (ok ? 0 : test == 0 ? 2 : 1)
                        && ItemStack
                            .areItemStacksEqual(bend.getStackInSlot(bend.getInputSlot()), ok && !wire ? ingot : null)
                        && ItemStack
                            .areItemStacksEqual(draw.getStackInSlot(draw.getInputSlot()), ok && wire ? ingot : null),
                    "only chosen machine received one");
                inlet.setInventorySlotContents(0, plate.copy());
                bend.setInventorySlotContents(bend.getInputSlot(), null);
                draw.setInventorySlotContents(draw.getInputSlot(), null);
            }
        } finally {
            buf.release();
            FabricationPair.clearTotals();
        }
        System.out.println("GTIE PASS: M1ak last ingot, both machines separately, blocked split, stale and replay");
    }

    private void checkRepeatPacket(FabricationPlan page) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            int end = buf.writerIndex();
            FabricationPlan decoded = FabricationPlan.read(buf, owner.dimension);
            require(
                decoded != null && decoded.previousTotals[0] == 3
                    && decoded.previousTotals[1] == 4
                    && decoded.stock.same(page.stock),
                "last confirmed goals");
            buf.setIndex(0, end - 1);
            require(FabricationPlan.read(buf, owner.dimension) == null, "truncated repeat");
            buf.setIndex(0, end);
            buf.setByte(end - 1, 65);
            require(FabricationPlan.read(buf, owner.dimension) == null, "oversize repeat");
            buf.readerIndex(0);
            buf.setShort(end - 2, 4);
            require(FabricationPlan.read(buf, owner.dimension) == null, "zero repeat");
        } finally {
            buf.release();
        }
    }

    private void checkRepeat(Pos pos, TileEntityChest chest, ItemStack steel, ItemStack wires, NBTTagCompound root,
        NBTTagCompound preset) {
        ItemStack copper = chest.getStackInSlot(0)
            .copy();
        ToolSmoke.Tester fresh = new ToolSmoke.Tester((WorldServer) owner.worldObj, owner.getGameProfile());
        fresh.setPosition(owner.posX, owner.posY, owner.posZ);
        FabricationPlan blank = FabricationPair.bind(fresh, pos, chest)
            .openingPreview();
        require(blank.stock != null && blank.previousTotals == null, "same profile in a fresh session");
        FabricationPair source = FabricationPair.bind(owner, pos, chest);
        FabricationPlan page = source.openingPreview();
        require(page.previousTotals[0] == 1 && page.previousTotals[1] == 3, "edited totals replaced the last pair");
        FabricationPlan edited = page.stock.topUp(page, 3, 4);
        north.setInventorySlotContents(0, GTUtility.copyAmount(3, wires));
        require(!source.confirm(edited) && count(chest, copper) == 5, "stale edits leave input intact");
        page = FabricationPair.bind(owner, pos, chest)
            .openingPreview();
        require(
            page.previousTotals[0] == 1 && page.previousTotals[1] == 3 && page.stock.topUp(page, 1, 3) == null,
            "covered totals, rejected edit not remembered");
        north.setInventorySlotContents(0, null);
        source = FabricationPair.bind(owner, pos, chest);
        page = source.openingPreview();
        FabricationPlan more = page.stock.topUp(page, page.previousTotals[0], page.previousTotals[1]);
        require(more.single == 1 && more.inputs() == 2 && more.lanes[1].forecast.stackSize == 4, "fresh withdrawal");
        bender.setOwnerUuid(UUID.randomUUID());
        try {
            require(!source.confirm(more) && count(chest, copper) == 5, "repeat lost access");
        } finally {
            bender.setOwnerUuid(owner.getUniqueID());
        }
        root.setTag(FabricationPreset.KEY, preset.copy());
        require(
            FabricationPair.bind(owner, pos, chest)
                .openingPreview().previousTotals == null,
            "preset wins");
        root.removeTag(FabricationPreset.KEY);
        inlet.setInventorySlotContents(0, null);
        chest.setInventorySlotContents(0, steel.copy());
        chest.setInventorySlotContents(1, copper);
        page = FabricationPair.bind(owner, pos, chest)
            .openingPreview();
        require(page.stock != null && page.previousTotals == null, "different input and product");
        chest.setInventorySlotContents(0, copper);
        chest.setInventorySlotContents(1, null);
        FabricationPair.clearTotals();
        require(
            FabricationPair.bind(owner, pos, chest)
                .openingPreview().previousTotals == null,
            "session cleanup");
        System.out
            .println("GTIE PASS: M1aj repeat, held, withdrawal, stale, access, recipe, preset, packet and session");
    }

    private void checkTotalsPacket(FabricationPlan page) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            int end = buf.writerIndex();
            FabricationPlan decoded = FabricationPlan.read(buf, owner.dimension);
            require(decoded != null && page.stock.same(decoded.stock), "stock totals display");
            buf.setIndex(0, end - 1);
            require(FabricationPlan.read(buf, owner.dimension) == null, "truncated totals");
            buf.setIndex(0, end);
            buf.setShort(end - 3, 1729);
            require(FabricationPlan.read(buf, owner.dimension) == null, "oversized buffer");
            for (int[] pair : new int[][] { { 0, 4 }, { 3, 65 }, { 1, 1 }, { 6, 5 }, { 255, 4 } }) {
                buf.clear();
                buf.writeLong(17)
                    .writeByte(pair[0])
                    .writeByte(pair[1]);
                require(FabricationUI.Command.read(page, 6, 17, buf) == null, "bad totals");
            }
            buf.clear();
            buf.writeLong(17)
                .writeByte(3)
                .writeByte(4);
            require(FabricationUI.Command.read(page, 6, 18, buf) == null, "stale totals revision");
            buf.readerIndex(0);
            FabricationUI.Command cmd = FabricationUI.Command.read(page, 6, 17, buf);
            require(
                cmd != null && !cmd.saveOnly && cmd.order.same(page.select(2, 2)) && cmd.order.stock.required[0] == 3,
                "only quantities");
            buf.readerIndex(0);
            buf.writeByte(0);
            require(FabricationUI.Command.read(page, 6, 17, buf) == null, "extra totals data");
        } finally {
            buf.release();
        }
    }

    private void checkCoveredRefill(Pos pos, TileEntityChest chest, ItemStack[] feeds, ItemStack plates,
        ItemStack wires, PacketBuffer packet) {
        boolean shared = feeds[0].isItemEqual(feeds[1]);
        // Each direction with and without a staged ingot. A withdrawal invalidates even a fully priced refill.
        for (int lane = 0; lane < 2; lane++) {
            ItemStack feed = feeds[lane];
            for (int staged = 0; staged <= 1; staged++) {
                ItemStack covered = lane == 0 ? GTUtility.copyAmount(3, wires) : plates.copy();
                north.setInventorySlotContents(0, covered.copy());
                chest.setInventorySlotContents(0, null);
                chest.setInventorySlotContents(7, staged == 0 ? null : GTUtility.copyAmount(1, feed));
                for (boolean stale : new boolean[] { true, false }) {
                    owner.inventory.mainInventory[9] = GTUtility.copyAmount(4, feed);
                    FabricationPair source = FabricationPair.bind(owner, pos, chest);
                    require(source.openingForTool() == null && source.canViewMaterials(owner), "single refill view");
                    MaterialList list = source.materials();
                    packet.clear();
                    list.write(packet);
                    MaterialList copy = MaterialList.read(packet, owner.dimension);
                    require(
                        copy != null && copy.deposit
                            && copy.fromPreset
                            && copy.shared() == shared
                            && copy.quantity(lane) == 2
                            && copy.quantity(1 - lane) == 0
                            && copy.energy(1 - lane) == 0
                            && copy.transferCount() == 2 - staged,
                        "covered product costs nothing");
                    if (!shared && lane == 1 && !stale && staged == 0) checkRefillCharge(source, copy, packet);
                    if (stale) north.setInventorySlotContents(0, null);
                    require(source.deposit(list) != stale && !source.deposit(list), "single recheck");
                    int moved = stale ? 0 : 2 - staged;
                    require(
                        count(owner.inventory, feed) == 4 - moved && count(chest, feed) == staged + moved,
                        "exact deficit only");
                    if (stale) north.setInventorySlotContents(0, covered.copy());
                }
                FabricationPlan page = FabricationPair.bind(owner, pos, chest)
                    .openingForTool();
                require(
                    page.supply.active == lane && page.supply.order(page)
                        .inputs() == 2 && ItemStack.areItemStacksEqual(north.getStackInSlot(0), covered),
                    "only uncovered machine");
                chest.setInventorySlotContents(1, null);
            }
            if (!shared) checkSpareIngot(pos, chest, lane, feed, feeds[1 - lane]);
        }
        chest.setInventorySlotContents(7, null);
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(3, wires));
        FabricationPair covered = FabricationPair.bind(owner, pos, chest);
        require(covered.openingForTool() == null && covered.materials() == null, "no deposit when both covered");
        north.setInventorySlotContents(0, null);
        inlet.setInventorySlotContents(0, null);
        if (shared) System.out
            .println("GTIE PASS: M1cf covered wire or plate, both funded, stale stock, exact refill and replay");
    }

    private void checkSeriesRefill(Pos pos, TileEntityChest chest, ItemStack steel, ItemStack copper, ItemStack plate,
        PacketBuffer packet) {
        ItemStack[] bag = owner.inventory.mainInventory;
        for (int test = 0; test < 6; test++) {
            bag[9] = GTUtility.copyAmount(2, steel);
            bag[10] = GTUtility.copyAmount(3, copper);
            north.setInventorySlotContents(0, GTUtility.copyAmount(2, plate));
            FabricationPair producer = FabricationPair.bind(owner, pos, chest);
            require(producer.openingForTool() == null, "empty upstream inlet");
            MaterialList offer = producer.materials();
            require(
                offer.batchLimit == 2 && offer.transferCount() == 2 && offer.batches(3) == null,
                "one order needs copper, two also need steel");
            packet.clear();
            offer.write(packet);
            MaterialList copy = MaterialList.read(packet, owner.dimension);
            MaterialList shopping = copy.estimate(3);
            require(
                shopping.bring(0) == 2 && shopping.bring(1) == 2 && !shopping.canTransfer() && copy.batches(3) == null,
                "both missing metals in the plan");
            MaterialList expanded = copy.batches(2);
            require(
                expanded.toDeposit(0) == 2 && expanded.toDeposit(1) == 3
                    && expanded.transferCount() == 5
                    && expanded.energy(0) + expanded.energy(1) == 15552,
                "one combined production quote");
            int limit = packet.writerIndex() - 6 - 15 - 1;
            require(packet.getUnsignedByte(limit) == 2, "encoded batch ceiling");
            packet.readerIndex(0);
            packet.setByte(limit, 3);
            require(MaterialList.read(packet, owner.dimension) == null, "reject inflated limit");
            if (test == 0) north.setInventorySlotContents(0, plate);
            if (test == 1) bag[9] = GTUtility.copyAmount(1, steel);
            if (test == 2) bender.setOwnerUuid(UUID.randomUUID());
            boolean ok = test == 5;
            try {
                require(
                    producer.deposit(offer, test == 3 ? 3 : 2, test == 4) == ok && !producer.deposit(offer, 2),
                    "series deposit is exact and single-use");
                require(
                    count(chest, steel) == (ok ? 2 : 0) && count(chest, copper) == (ok ? 3 : 0)
                        && count(owner.inventory, steel) == (ok ? 0 : test == 1 ? 1 : 2)
                        && count(owner.inventory, copper) == (ok ? 0 : 3),
                    "series conservation");
            } finally {
                bender.setOwnerUuid(owner.getUniqueID());
            }
        }
        FabricationPlan route = FabricationPair.bind(owner, pos, chest)
            .openingForTool()
            .goalRoute();
        require(
            route.supply.production(route, 2)
                .inputs() == 5,
            "reopen with real inputs");
        chest.setInventorySlotContents(0, null);
        chest.setInventorySlotContents(1, null);
        bag[9] = bag[10] = null;
        System.out.println("GTIE PASS: M1cj two upstream batches, pocket, changed stock, access, replay");
    }

    private void checkRefillCharge(FabricationPair source, MaterialList copy, PacketBuffer packet) {
        StageWork job = copy.stock.processing;
        require(
            job != null && job.bends == 1
                && job.draws == 3
                && job.energy() == 40704
                && copy.energy(0) == 0
                && copy.energy(1) == 3200
                && source.power(owner) != null,
            "both stages before deposit");
        // This empty inlet has no staged counts. Two draws cannot consume the three saved wires evenly.
        int draws = packet.writerIndex() - 6 - 7;
        require(packet.getUnsignedByte(draws) == 3, "encoded draw count");
        packet.readerIndex(0);
        packet.setByte(draws, 2);
        require(MaterialList.read(packet, owner.dimension) == null, "fractional receiving cycle");
        long charge = mill.getStoredEU();
        try {
            require(mill.setStoredEU(19199), "set one EU short");
            BatchPower.Sample low = source.receiverPower(owner);
            require(
                low != null && low.mill.required(job.draws, job.perCycle(1)) - low.mill.stored == 1
                    && low.mill.fundedCycles(job.draws, job.perCycle(1)) == 2,
                "third draw unfunded");
            require(
                mill.setStoredEU(19200) && source.receiverPower(owner).mill.stored == 19200,
                "refill live recovery");
            bender.setOwnerUuid(UUID.randomUUID());
            require(source.power(owner) == null && source.receiverPower(owner) == null, "refill power access revoked");
        } finally {
            bender.setOwnerUuid(owner.getUniqueID());
            mill.setStoredEU(charge);
        }
        System.out.println("GTIE PASS: M1ch both sections before deposit, 43904 EU, final draw, ownership and packet");
    }

    // A leftover ingot for the idle machine must survive both the top-up and the proposed load.
    private void checkSpareIngot(Pos pos, TileEntityChest chest, int lane, ItemStack feed, ItemStack spare) {
        ItemStack kept = GTUtility.copyAmount(1, spare);
        chest.setInventorySlotContents(7, kept.copy());
        owner.inventory.mainInventory[9] = GTUtility.copyAmount(2, feed);
        FabricationPair source = FabricationPair.bind(owner, pos, chest);
        require(source.openingForTool() == null && source.canViewMaterials(owner), "spare ingot quote");
        MaterialList list = source.materials();
        require(
            list.toDeposit(lane) == 2 && list.transferCount() == 2
                && source.deposit(list)
                && !source.deposit(list)
                && count(owner.inventory, feed) == 0
                && count(chest, feed) == 2
                && ItemStack.areItemStacksEqual(kept, chest.getStackInSlot(7)),
            "keep other raw input");
        FabricationPlan route = FabricationPair.bind(owner, pos, chest)
            .openingForTool()
            .goalRoute();
        FabricationPlan order = route.supply.order(route);
        require(order.single == lane && order.slot(lane) == 0 && order.inputs() == 2, "spare excluded from order");
        chest.setInventorySlotContents(0, null);
        chest.setInventorySlotContents(7, null);
    }

    // Same downstream request as the staged split below. Never spend a shared ingot twice.
    private void checkCommonSeries(Pos pos, TileEntityChest chest, ItemStack copper, ItemStack wires,
        PacketBuffer packet) {
        ItemStack[] bag = owner.inventory.mainInventory;
        for (int test = 0; test <= 6; test++) {
            boolean empty = test == 0 || test == 6;
            int carried = test == 0 ? 6 : empty ? 7 : 8;
            chest.setInventorySlotContents(7, empty ? null : GTUtility.copyAmount(1, copper));
            bag[9] = GTUtility.copyAmount(2, copper);
            bag[10] = GTUtility.copyAmount(carried - 2, copper);
            FabricationPair source = FabricationPair.bind(owner, pos, chest);
            require(source.openingForTool() == null, "common inventory review");
            MaterialList offer = source.materials();
            packet.clear();
            offer.write(packet);
            MaterialList copy = MaterialList.read(packet, owner.dimension);
            require(
                copy != null && copy.batchLimit == (test == 0 ? 1 : 2) && copy.batches(3) == null,
                "one physical stack limits both recipes");
            if (test == 0) {
                MaterialList missing = copy.estimate(2);
                require(
                    missing.bring(0) == 1 && missing.bring(1) == 0
                        && !missing.canTransfer()
                        && copy.batches(2) == null
                        && copy.groupLimit(false) == 18
                        && copy.estimate(18)
                            .total() == 63
                        && copy.estimate(19) == null,
                    "price unfunded shared orders without authorizing a debit");
            } else {
                MaterialList group = copy.batches(2);
                require(
                    group.shared() && group.quantity(0) == 4
                        && group.quantity(1) == 3
                        && group.transferCount() == (empty ? 7 : 6)
                        && group.toDeposit(1) == 0,
                    "shared group cost");
            }
            if (test == 1) bag[10].stackSize--;
            if (test == 2) north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
            if (test == 3) bender.setOwnerUuid(UUID.randomUUID());
            if (test == 4) chest.setInventorySlotContents(7, GTUtility.copyAmount(2, copper));
            int held = count(chest, copper), pocket = count(owner.inventory, copper);
            boolean accepted = test >= 5;
            require(source.deposit(offer, 2) == accepted && !source.deposit(offer, 2), "common refill approval");
            require(
                count(chest, copper) == (accepted ? 7 : held)
                    && count(owner.inventory, copper) + count(chest, copper) == pocket + held,
                "conserve shared ingots");
            if (accepted) require(chest.getStackInSlot(empty ? 0 : 7).stackSize == 7, "one slot");
            bender.setOwnerUuid(owner.getUniqueID());
            north.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(empty ? 0 : 7, null);
        }
        bag[9] = bag[10] = null;
        System.out.println("GTIE PASS: M1cl unfunded shared estimate, one missing, stack limit and no transfer");
    }

    private void checkFundedSeries(Pos pos, TileEntityChest chest, ItemStack copper, ItemStack wires,
        PacketBuffer packet) {
        ItemStack[] bag = owner.inventory.mainInventory;
        for (int test = 0; test <= 8; test++) {
            int staged = test == 8 ? 7 : 4;
            int carried = test == 0 ? 2 : test == 8 ? 4 : 3;
            int first = test == 8 ? 3 : 2;
            chest.setInventorySlotContents(7, GTUtility.copyAmount(staged, copper));
            require(count(chest, null) == staged, "only the funded stack before opening");
            bag[9] = GTUtility.copyAmount(1, copper);
            bag[10] = GTUtility.copyAmount(carried - 1, copper);
            FabricationPair source = FabricationPair.bind(owner, pos, chest);
            FabricationPlan lid = source.openingForTool();
            require(
                lid.splitSupply() && lid.supply.order(lid)
                    .inputs() == 4,
                "funded lid keeps one order");
            source.preferRefill = true;
            require(source.openingForTool() == null && source.canViewMaterials(owner), "side extends funded pair");
            MaterialList list = source.materials();
            packet.clear();
            list.write(packet);
            MaterialList copy = MaterialList.read(packet, owner.dimension);
            require(
                copy != null && copy.firstGroup() == first
                    && copy.batches(first - 1) == null
                    && copy.batchLimit == (test == 0 ? 1 : first)
                    && copy.batches(first + 1) == null,
                "start above all funded orders");
            if (test == 0) {
                require(
                    !copy.canTransfer() && copy.estimate(first)
                        .bring(0) == 1,
                    "short by one, review only");
                packet.readerIndex(0);
                packet.setByte(1, packet.getUnsignedByte(1) | 1);
                require(MaterialList.read(packet, owner.dimension) == null, "no forged funded deposit");
            } else require(
                copy.batches(first)
                    .transferCount() == carried,
                "credit staged stack exactly once");
            if (test == 2) chest.setInventorySlotContents(7, GTUtility.copyAmount(5, copper));
            if (test == 3) bag[10].stackSize--;
            if (test == 4) north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
            if (test == 5) bender.setOwnerUuid(UUID.randomUUID());
            if (test == 6) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
            int held = count(chest, copper), pocket = count(owner.inventory, copper);
            boolean accepted = test >= 7;
            require(
                source.deposit(list, test == 1 ? 1 : first) == accepted && !source.deposit(list, first),
                "extension revalidation and replay " + test);
            require(
                count(chest, copper) == held + (accepted ? carried : 0)
                    && count(owner.inventory, copper) + count(chest, copper) == held + pocket,
                "funded refill conservation");
            if (accepted) {
                FabricationPlan next = FabricationPair.bind(owner, pos, chest)
                    .openingForTool();
                require(
                    next.splitSupply() && next.slot(0) == 7
                        && next.supply.production(next, first)
                            .inputs() == staged + carried,
                    "separate load after extending");
            }
            bender.setOwnerUuid(owner.getUniqueID());
            inlet.setInventorySlotContents(0, null);
            north.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(7, null);
        }
        bag[9] = bag[10] = null;
        System.out.println("GTIE PASS: M1cm funded side, 4+3, 7+4, stale stocks, access, replay and lid");
    }

    private void checkSeriesTransfer(ItemStack plates, ItemStack wires, NBTTagCompound root, PacketBuffer packet) {
        NBTTagCompound saved = root.getCompoundTag(FabricationPreset.KEY);
        Pos pos = new Pos(owner.dimension, north.xCoord, north.yCoord, north.zCoord);
        IInventory output = (IInventory) owner.worldObj.getTileEntity(origin.x - 1, origin.y, origin.z + 1);
        require(count(output, null) == 0 && count(inlet, null) == 0 && count(north, null) == 0, "empty route");
        for (int test = 0; test < 8; test++) {
            boolean staged = test == 6;
            if (staged) {
                inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                inlet.setInventorySlotContents(7, GTUtility.copyAmount(1, plates));
            }
            north.setInventorySlotContents(0, GTUtility.copyAmount(test == 7 ? 12 : 4, plates));
            north.setInventorySlotContents(1, GTUtility.copyAmount(test == 7 ? 18 : 6, wires));
            BufferRoute route = BufferRoute.bind(owner, pos, north);
            BufferOffer page = route.preview();
            int limit = test == 7 ? 5 : 2;
            require(page.seriesLimit() == limit && page.series(limit + 1) == null, "series output ceiling");
            packet.clear();
            page.write(packet);
            require(packet.readableBytes() <= 16384, "bounded quote");
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            require(
                copy != null && copy.seriesLimit() == limit
                    && copy.series(2).count == (staged ? 3 : 4)
                    && copy.series(2).extra == (staged ? 5 : 6),
                "series inlet credit " + test);
            packet.clear();
            packet.writeLong(91);
            require(page.request(9, 91, packet) == page.preset, "one order still available");
            for (int invalid : new int[] { 0, 1, limit + 1, 255 }) {
                packet.clear();
                packet.writeLong(91)
                    .writeByte(invalid);
                require(page.request(BufferOffer.SERIES, 91, packet) == null, "unquoted order count");
            }
            packet.clear();
            packet.writeLong(91)
                .writeByte(2);
            require(page.request(BufferOffer.SERIES, 92, packet) == null, "wrong revision");
            packet.readerIndex(0);
            packet.writeByte(0);
            require(page.request(BufferOffer.SERIES, 91, packet) == null, "trailing data");
            packet.clear();
            packet.writeLong(91)
                .writeByte(limit);
            Selection request = page.request(BufferOffer.SERIES, 91, packet);
            require(request != null && request.cycles(0) == limit && request.cycles(1) == 3 * limit, "whole jobs");
            if (test == 0) north.setInventorySlotContents(1, GTUtility.copyAmount(5, wires));
            if (test == 1) inlet.setInventorySlotContents(0, plates.copy());
            if (test == 2) bender.setOwnerUuid(UUID.randomUUID());
            if (test == 3) root.removeTag(FabricationPreset.KEY);
            if (test == 4) for (int i = 1; i < BufferOffer.SLOTS; i++)
                output.setInventorySlotContents(i, GTUtility.copyAmount(52, FabricationSmoke.output(1)));
            int before = count(inlet, null), left = count(north, plates), right = count(north, wires);
            boolean ok = test >= 5;
            require(
                route.confirm(request) == ok && !route.confirm(request) && !route.confirm(page.preset),
                "validate once " + test);
            require(
                count(inlet, null) == (ok ? 5 * limit : before)
                    && count(north, plates) == left - (ok ? request.count : 0)
                    && count(north, wires) == right - (ok ? request.extra : 0),
                "series balances " + test);
            bender.setOwnerUuid(owner.getUniqueID());
            root.setTag(FabricationPreset.KEY, saved);
            if (test == 4) for (int i = 1; i < BufferOffer.SLOTS; i++) output.setInventorySlotContents(i, null);
            FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
            require((receipt != null) == ok, "only a real transfer offers processing");
            if (ok) {
                FabricationPair receiver = FabricationPair.bind(owner, origin, inlet);
                receiver.transfer = receipt;
                FabricationPlan next = receiver.openingForTool();
                FabricationPreset proposal = receiver.preset(next);
                require(
                    proposal.fromTransfer() && proposal.bend == limit
                        && proposal.wire == limit * 3
                        && count(inlet, plates) == 2 * limit
                        && count(inlet, wires) == 3 * limit,
                    "scaled receipt");
                root.removeTag(FabricationPreset.KEY);
                require(
                    !receiver.confirm(
                        proposal.route(next)
                            .select(limit, 3 * limit))
                        && count(inlet, null) == limit * 5,
                    "preset revoked before processing");
                root.setTag(FabricationPreset.KEY, saved);
            }
            for (int slot : new int[] { 0, 1, 7 }) inlet.setInventorySlotContents(slot, null);
            north.setInventorySlotContents(0, null);
            north.setInventorySlotContents(1, null);
        }
        System.out
            .println("GTIE PASS: M1co grouped transfer, 4+6, staged credit, output cap, stale, permissions and replay");
    }

    private void checkCommonLoad(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack copper, ItemStack wires) {
        try {
            for (int test = 0; test < 4; test++) {
                chest.setInventorySlotContents(0, GTUtility.copyAmount(8, copper));
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan route = source.openingForTool();
                FabricationPlan load = route.supply.production(route, 2);
                require(
                    load.shared() && load.inputs() == 7 && route.supply.production(route, 3) == null,
                    "shared load ceiling");
                if (test == 0) chest.setInventorySlotContents(0, GTUtility.copyAmount(7, copper));
                if (test == 1) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                if (test == 2) bender.setOwnerUuid(UUID.randomUUID());
                boolean accepted = test == 3;
                require(source.confirm(load) == accepted && !source.confirm(load), "shared load approval");
                require(
                    count(chest, copper) == (accepted ? 1 : test == 0 ? 7 : 8)
                        && ItemStack.areItemStacksEqual(
                            bend.getStackInSlot(bend.getInputSlot()),
                            accepted ? GTUtility.copyAmount(4, copper) : null)
                        && ItemStack.areItemStacksEqual(
                            draw.getStackInSlot(draw.getInputSlot()),
                            accepted ? GTUtility.copyAmount(3, copper) : null),
                    "split once or leave untouched");
                inlet.setInventorySlotContents(0, null);
                bender.setOwnerUuid(owner.getUniqueID());
            }
        } finally {
            bender.setOwnerUuid(owner.getUniqueID());
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
        }
        System.out.println("GTIE PASS: M1ck seven shared ingots, four plus three, stale, ownership and replay");
    }

    private void checkSharedPresetRefill(Pos pos, TileEntityChest chest, ItemStack copper, ItemStack plates,
        ItemStack wires, NBTTagCompound root) {
        ItemStack[] bag = owner.inventory.mainInventory, original = bag.clone();
        NBTTagCompound saved = root.getCompoundTag(FabricationPreset.KEY);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int slot = 0; slot < bag.length; slot++) if (slot != owner.inventory.currentItem) bag[slot] = null;
            checkCoveredRefill(pos, chest, new ItemStack[] { copper, copper }, plates, wires, packet);
            chest.setInventorySlotContents(0, null);
            checkCommonSeries(pos, chest, copper, wires, packet);
            checkFundedSeries(pos, chest, copper, wires, packet);
            checkSeriesTransfer(plates, wires, root, packet);
            for (int test = 0; test <= 10; test++) {
                int staged = test == 7 ? 0 : test == 8 ? 1 : 2;
                boolean stocked = test == 10;
                if (stocked) {
                    inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
                    north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                    staged = 1;
                }
                int required = stocked ? 2 : 4;
                chest.setInventorySlotContents(0, null);
                chest.setInventorySlotContents(7, staged == 0 ? null : GTUtility.copyAmount(staged, copper));
                bag[9] = GTUtility.copyAmount(1, copper);
                bag[10] = test == 0 ? null : GTUtility.copyAmount(5, copper);
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                if (staged == 2) {
                    require(
                        source.openingForTool()
                            .shared(),
                        "manual split on lid");
                    source.preferRefill = true;
                }
                require(source.openingForTool() == null && source.canViewMaterials(owner), "shared preset " + test);
                MaterialList list = source.materials();
                packet.clear();
                list.write(packet);
                MaterialList copy = MaterialList.read(packet, owner.dimension);
                require(
                    copy != null && copy.fromPreset
                        && copy.shared()
                        && copy.deposit == (test != 0)
                        && copy.total() == required
                        && copy.staged(0) == staged
                        && copy.staged(1) == 0
                        && copy.quantity(0) == required / 2
                        && copy.quantity(1) == required / 2
                        && copy.transferCount() == required - staged
                        && copy.toDeposit(1) == 0
                        && copy.bring(0) == (test == 0 ? 1 : 0)
                        && copy.pocket[1] == 0,
                    "shared totals " + test);
                if (test == 0) {
                    for (int offset : new int[] { 1, 4 }) {
                        packet.readerIndex(0);
                        packet.setByte(packet.writerIndex() - offset, 1);
                        require(MaterialList.read(packet, owner.dimension) == null, "reject double count");
                        packet.setByte(packet.writerIndex() - offset, 0);
                    }
                    packet.readerIndex(0);
                    packet.writerIndex(packet.writerIndex() - 1);
                    require(MaterialList.read(packet, owner.dimension) == null, "truncated inlet");
                }
                if (test == 1) bag[10].stackSize--;
                if (test == 2) chest.setInventorySlotContents(0, GTUtility.copyAmount(1, copper));
                if (test == 3) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
                if (test == 4) north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                if (test == 5) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 6) root.removeTag(FabricationPreset.KEY);
                int pocket = count(owner.inventory, copper), held = count(chest, null);
                boolean accept = test >= 7;
                require(source.deposit(list) == accept && !source.deposit(list), "one shared deposit " + test);
                int moved = accept ? required - staged : 0;
                require(
                    count(owner.inventory, copper) == pocket - moved && count(chest, copper) == held + moved,
                    "shared conservation " + test);
                bender.setOwnerUuid(owner.getUniqueID());
                root.setTag(FabricationPreset.KEY, saved);
                if (accept) {
                    FabricationPlan page = FabricationPair.bind(owner, pos, chest)
                        .openingForTool();
                    require(
                        page.splitSupply() && page.slot(0) == (staged == 0 ? 0 : 7)
                            && page.supply.order(page)
                                .inputs() == required,
                        "separate suggested load " + test);
                }
                north.setInventorySlotContents(0, null);
                inlet.setInventorySlotContents(0, null);
            }
        } finally {
            bender.setOwnerUuid(owner.getUniqueID());
            root.setTag(FabricationPreset.KEY, saved);
            System.arraycopy(original, 0, bag, 0, bag.length);
            chest.setInventorySlotContents(7, null);
            packet.release();
        }
        System.out.println("GTIE PASS: M1ce shared preset, empty, staged, stock, rights, stale, replay and packet");
    }

    private void checkSharedSupply(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack wires, NBTTagCompound root) {
        ItemStack oldCopper = chest.getStackInSlot(0)
            .copy(),
            steel = chest.getStackInSlot(1)
                .copy();
        ItemStack steelPlate = north.getStackInSlot(0)
            .copy();
        NBTTagCompound previous = (NBTTagCompound) root.getCompoundTag(FabricationPreset.KEY)
            .copy();
        ItemStack plates = GTOreDictUnificator.get(OrePrefixes.plate, Materials.Copper, 2);
        ItemStack copper = GTUtility.copyAmount(6, oldCopper);
        try {
            inlet.setInventorySlotContents(0, plates.copy());
            inlet.setInventorySlotContents(1, GTUtility.copyAmount(3, wires));
            FabricationPair receiver = FabricationPair.bind(owner, origin, inlet);
            require(
                receiver.submit(
                    receiver.preview()
                        .select(1, 3),
                    true),
                "save copper demand");
            NBTTagCompound saved = (NBTTagCompound) root.getCompoundTag(FabricationPreset.KEY)
                .copy();
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
            north.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(1, null);
            checkSharedPresetRefill(pos, chest, copper, plates, wires, root);
            checkCommonLoad(pos, chest, bend, draw, copper, wires);
            chest.setInventorySlotContents(0, GTUtility.copyAmount(3, copper));
            FabricationPlan shortStack = FabricationPair.bind(owner, pos, chest)
                .openingPreview();
            require(
                shortStack.shared() && shortStack.goalRoute() == null
                    && shortStack.select(2, 2) == null
                    && shortStack.select(1, 1) != null,
                "no partial preset when both recipes compete for three ingots");
            for (int test = 0; test <= 6; test++) {
                chest.setInventorySlotContents(0, copper.copy());
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                require(
                    page != null && page.splitSupply() && page.target(0) == 2 && page.target(1) == 3,
                    "shared demand");
                FabricationPlan order = page.supply.order(page);
                require(
                    order.shared() && order.inputs() == 4
                        && order.remaining(0, true).stackSize == 2
                        && order.lanes[0].forecast.stackSize == 2
                        && order.lanes[1].forecast.stackSize == 4,
                    "rounded split");
                if (test == 0) {
                    checkProductionPacket(page, page);
                    chest.setInventorySlotContents(0, GTUtility.copyAmount(5, copper));
                }
                if (test == 1) inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
                if (test == 2) root.removeTag(FabricationPreset.KEY);
                if (test == 3) north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                if (test == 4) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 5) {
                    inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
                    order = page.select(1, 2);
                }
                try {
                    require(source.confirm(order) == (test == 6) && !source.confirm(order), "shared recheck " + test);
                    ItemStack charged = test == 6 ? GTUtility.copyAmount(2, copper) : null;
                    require(
                        count(chest, null) == (test == 6 ? 2 : test == 0 ? 5 : 6)
                            && ItemStack.areItemStacksEqual(bend.getStackInSlot(bend.getInputSlot()), charged)
                            && ItemStack.areItemStacksEqual(draw.getStackInSlot(draw.getInputSlot()), charged)
                            && count(north, null) == (test == 3 ? 1 : 0)
                            && count(inlet, null) == (test == 1 || test == 5 ? 1 : 0),
                        "one debit, no transfer " + test);
                } finally {
                    bender.setOwnerUuid(owner.getUniqueID());
                    root.setTag(FabricationPreset.KEY, saved.copy());
                    north.setInventorySlotContents(0, null);
                    inlet.setInventorySlotContents(0, null);
                }
            }
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            north.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            FabricationPair exact = FabricationPair.bind(owner, pos, chest);
            FabricationPlan page = exact.openingPreview();
            require(
                page.splitSupply() && page.target(0) == 1
                    && page.target(1) == 2
                    && exact.confirm(page.supply.order(page))
                    && count(chest, null) == 0
                    && count(north, wires) == 1
                    && count(inlet, plates) == 1,
                "exact shared debit");
        } finally {
            root.setTag(FabricationPreset.KEY, previous);
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            chest.setInventorySlotContents(0, oldCopper);
            chest.setInventorySlotContents(1, steel);
            north.setInventorySlotContents(0, steelPlate);
            inlet.setInventorySlotContents(0, null);
            inlet.setInventorySlotContents(1, null);
        }
        System.out.println(
            "GTIE PASS: M1ah shared input, 2+2 of 6, 1+1 of 2, shortage, stale edits, rights, packet and replay");
    }

    private void checkSingleInput(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack wires) {
        ItemStack copper = chest.getStackInSlot(0)
            .copy(),
            steel = chest.getStackInSlot(1)
                .copy();
        ItemStack plate = north.getStackInSlot(0)
            .copy();
        try {
            chest.setInventorySlotContents(1, null);
            FabricationPlan split = FabricationPair.bind(owner, pos, chest)
                .openingPreview();
            require(split != null && split.shared() && split.goalRoute() == null, "two shortages keep manual split");
            inlet.setInventorySlotContents(0, plate.copy());
            // Simulate two candidate recipes for the same missing wire. No machine may win by iteration order.
            FabricationPlan ambiguous = split.select(1, 1);
            ambiguous.lanes[0] = ambiguous.lanes[1];
            BufferRoute supply = BufferRoute
                .bind(owner, new Pos(pos.dimension, north.xCoord, pos.y, north.zCoord), north);
            require(
                supply.proposeFromStack(ambiguous, ambiguous) == null && ambiguous.supply == null,
                "ambiguous producer");
            for (int test = 0; test < 6; test++) {
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                require(
                    page != null && page.shared()
                        && page.select(1, 1) != null
                        && page.supply != null
                        && page.supply.active == 1
                        && page.supply.product(page, 0)
                            .isItemEqual(plate)
                        && !page.lanes[0].forecast.isItemEqual(plate)
                        && page.supply.missing(1) == 3,
                    "steel covered without steel ingots");
                FabricationPlan order = page.supply.order(page);
                require(
                    order.single == 1 && order.inputs() == 2 && order.lanes[1].forecast.stackSize == 4,
                    "round wire cycles");
                if (test == 0) {
                    checkTopUpPacket(page, order);
                    inlet.setInventorySlotContents(0, null);
                }
                if (test == 1) chest.setInventorySlotContents(1, steel.copy());
                if (test == 2) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 3) north.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
                if (test == 4) chest.setInventorySlotContents(0, GTUtility.copyAmount(3, copper));
                try {
                    require(
                        source.confirm(order) == (test == 5) && !source.confirm(order),
                        "single stack recheck " + test);
                    require(
                        count(chest, copper) == (test == 5 ? 2 : test == 4 ? 3 : 4)
                            && count(chest, steel) == (test == 1 ? 2 : 0)
                            && bend.getStackInSlot(bend.getInputSlot()) == null
                            && ItemStack.areItemStacksEqual(
                                draw.getStackInSlot(draw.getInputSlot()),
                                test == 5 ? GTUtility.copyAmount(2, copper) : null),
                        "unique debit " + test);
                } finally {
                    bender.setOwnerUuid(owner.getUniqueID());
                    inlet.setInventorySlotContents(0, plate.copy());
                    north.setInventorySlotContents(1, null);
                    chest.setInventorySlotContents(1, null);
                    chest.setInventorySlotContents(0, copper.copy());
                }
            }
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            inlet.setInventorySlotContents(0, null);
            chest.setInventorySlotContents(0, GTUtility.copyAmount(1, steel));
            north.setInventorySlotContents(1, GTUtility.copyAmount(3, wires));
            FabricationPair source = FabricationPair.bind(owner, pos, chest);
            FabricationPlan page = source.openingPreview();
            require(
                page != null && page.single == 0
                    && page.supply.active == 0
                    && page.supply.missing(0) == 1
                    && page.supply.product(page, 1)
                        .isItemEqual(wires),
                "one ingot cannot split");
            FabricationPlan order = page.supply.order(page);
            checkTopUpPacket(page, order);
            require(
                source.confirm(order) && !source.confirm(order)
                    && count(chest, null) == 0
                    && ItemStack
                        .areItemStacksEqual(bend.getStackInSlot(bend.getInputSlot()), GTUtility.copyAmount(1, steel))
                    && draw.getStackInSlot(draw.getInputSlot()) == null
                    && count(north, wires) == 3,
                "only bend");
        } finally {
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            chest.setInventorySlotContents(0, copper);
            chest.setInventorySlotContents(1, steel);
            inlet.setInventorySlotContents(0, null);
            north.setInventorySlotContents(1, null);
        }
        System.out.println(
            "GTIE PASS: M1ag single input, shared split, one ingot, both machines, stock, access, packet, replay");
    }

    private void checkTopUp(Pos pos, TileEntityChest chest, MTEBasicMachine bend, MTEBasicMachine draw,
        ItemStack wires) {
        ItemStack copper = chest.getStackInSlot(0)
            .copy(),
            steel = chest.getStackInSlot(1)
                .copy();
        ItemStack plate = north.getStackInSlot(0)
            .copy();
        inlet.setInventorySlotContents(0, plate.copy());
        try {
            for (int test = 0; test < 6; test++) {
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingPreview();
                FabricationPlan route = page.goalRoute();
                require(
                    route != null && route.supply != null
                        && route.supply.oneMachine()
                        && route.target(0) == 0
                        && route.target(1) == 3,
                    "wire only");
                FabricationPlan order = route.supply.order(route);
                require(
                    order.single == 1 && order.inputs() == 2
                        && order.lanes[1].forecast.stackSize == 4
                        && route.select(0, 2) == null,
                    "exact wire load only");
                if (test == 0) checkTopUpPacket(page, order);
                if (test == 0) inlet.setInventorySlotContents(0, null);
                if (test == 1) north.setInventorySlotContents(0, GTUtility.copyAmount(2, plate));
                if (test == 2) north.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
                if (test == 3) bender.setOwnerUuid(UUID.randomUUID());
                try {
                    require(
                        source.submit(order, test == 4) == (test == 5) && !source.confirm(order),
                        "stale, save or replay " + test);
                } finally {
                    bender.setOwnerUuid(owner.getUniqueID());
                    north.setInventorySlotContents(0, plate.copy());
                    north.setInventorySlotContents(1, null);
                    inlet.setInventorySlotContents(0, plate.copy());
                }
                require(
                    count(chest, steel) == 2 && count(chest, copper) == (test == 5 ? 2 : 4)
                        && bend.getStackInSlot(bend.getInputSlot()) == null
                        && ItemStack.areItemStacksEqual(
                            draw.getStackInSlot(draw.getInputSlot()),
                            test == 5 ? GTUtility.copyAmount(2, copper) : null),
                    "wire debit " + test);
            }
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            chest.setInventorySlotContents(0, copper.copy());
            for (int slot = 1; slot <= 5; slot++) north.setInventorySlotContents(slot, GTUtility.copyAmount(64, wires));
            FabricationPlan covered = FabricationPair.bind(owner, pos, chest)
                .openingPreview();
            require(covered != null && covered.goalRoute() == null, "fully stocked keeps editor");
            inlet.setInventorySlotContents(0, null);
            FabricationPair source = FabricationPair.bind(owner, pos, chest);
            FabricationPlan page = source.openingPreview();
            FabricationPlan route = page.goalRoute();
            require(
                route != null && route.supply.buffered[1] == 320 && route.target(0) == 1 && route.target(1) == 0,
                "large covered wire stock");
            FabricationPlan order = route.supply.order(route);
            checkTopUpPacket(page, order);
            require(
                order.single == 0 && source.confirm(order)
                    && !source.confirm(order)
                    && count(chest, steel) == 1
                    && count(chest, copper) == 4
                    && ItemStack
                        .areItemStacksEqual(bend.getStackInSlot(bend.getInputSlot()), GTUtility.copyAmount(1, steel))
                    && draw.getStackInSlot(draw.getInputSlot()) == null
                    && count(north, wires) == 320,
                "steel only");
        } finally {
            bend.setInventorySlotContents(bend.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            chest.setInventorySlotContents(0, copper);
            chest.setInventorySlotContents(1, steel);
            north.setInventorySlotContents(0, plate);
            for (int slot = 1; slot <= 5; slot++) north.setInventorySlotContents(slot, null);
            inlet.setInventorySlotContents(0, null);
        }
        System.out.println(
            "GTIE PASS: M1af one producer each way, idle stock, 320 wires, changed stock, revoked, save, packet and replay");
    }

    private void checkTopUpPacket(FabricationPlan page, FabricationPlan expected) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            int end = buf.writerIndex();
            FabricationPlan copy = FabricationPlan.read(buf, owner.dimension);
            require(
                copy != null && copy.goalRoute() != null && page.goalRoute().supply.same(copy.goalRoute().supply),
                "one producer packet");
            StageWork saved = page.goalRoute().supply.processing;
            StageWork actual = copy.goalRoute().supply.processing;
            require(
                actual != null && actual.press() == saved.press()
                    && actual.mill() == saved.mill()
                    && actual.energy() == saved.energy(),
                "receiving work round trip");
            buf.setIndex(0, end - 1);
            require(FabricationPlan.read(buf, owner.dimension) == null, "short display");
            buf.setIndex(0, end);
            if (page.supply != null && page.supply.active >= 0) {
                buf.setByte(13, 2);
                require(FabricationPlan.read(buf, owner.dimension) == null, "bad producer");
                buf.setIndex(0, end);
                buf.setByte(13, page.supply.active);
                buf.setByte(end - 23, 0);
                require(FabricationPlan.read(buf, owner.dimension) == null, "missing covered material");
                buf.clear();
                page.write(buf);
            }
            buf.setShort(end - 3, 65535);
            require(FabricationPlan.read(buf, owner.dimension) == null, "invalid covered stock");
            buf.clear();
            buf.writeLong(7)
                .writeByte(1);
            if (page.single >= 0) {
                require(FabricationUI.Command.read(page, 1, 7, buf) == null, "no manual override at inlet");
                buf.readerIndex(0);
            }
            require(FabricationUI.Command.read(page, 5, 7, buf) == null, "no lane override");
            buf.setIndex(0, 8);
            require(FabricationUI.Command.read(page, 5, 8, buf) == null, "stale single approval");
            buf.readerIndex(0);
            FabricationUI.Command command = FabricationUI.Command.read(page, 5, 7, buf);
            require(command != null && !command.saveOnly && expected.same(command.order), "server chose active lane");
        } finally {
            buf.release();
        }
    }

    private void checkProductionBatches(Pos pos, TileEntityChest chest, MTEBasicMachine press, MTEBasicMachine draw,
        NBTTagCompound root) {
        ItemStack plate = north.getStackInSlot(0), copper = chest.getStackInSlot(0), steel = chest.getStackInSlot(1);
        NBTTagCompound preset = (NBTTagCompound) root.getCompoundTag(FabricationPreset.KEY)
            .copy();
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int test = 0; test < 6; test++) {
                north.setInventorySlotContents(0, GTUtility.copyAmount(2, plate));
                FabricationPair source = FabricationPair.bind(owner, pos, chest);
                FabricationPlan page = source.openingForTool();
                FabricationPlan route = page.goalRoute();
                require(
                    route.supply.oneMachine() && route.supply.order(route)
                        .inputs() == 2,
                    "first batch uses copper");
                if (test == 0) {
                    page.write(packet);
                    FabricationPlan decoded = FabricationPlan.read(packet, owner.dimension)
                        .goalRoute();
                    require(
                        decoded.supply.production(decoded, 2)
                            .inputs() == 5,
                        "two real targets on client");
                    for (int[] fields : new int[][] { { 8, 0 }, { 8, 1 }, { 8, 3 }, { 8, 255 }, { 7, 2 } }) {
                        packet.clear();
                        packet.writeLong(fields[0])
                            .writeByte(fields[1]);
                        require(
                            FabricationUI.Command.read(page, FabricationUI.PRODUCTION, 8, packet) == null,
                            "reject stale or impossible batch count");
                    }
                    packet.clear();
                    packet.writeLong(8)
                        .writeByte(2)
                        .writeByte(1);
                    require(
                        FabricationUI.Command.read(page, FabricationUI.PRODUCTION, 8, packet) == null,
                        "reject trailing fields");
                }
                packet.clear();
                packet.writeLong(8)
                    .writeByte(2);
                FabricationPlan load = FabricationUI.Command.read(page, FabricationUI.PRODUCTION, 8, packet).order;
                require(
                    load.inputs() == 5 && load.lanes[0].cycles == 2
                        && load.lanes[1].cycles == 3
                        && load.supply.required[0] == 4
                        && load.supply.required[1] == 6
                        && new StageWork(load).energy() == 15552,
                    "round after pooling");
                if (test == 0) north.setInventorySlotContents(0, plate);
                if (test == 1) inlet.setInventorySlotContents(0, plate.copy());
                if (test == 2) root.removeTag(FabricationPreset.KEY);
                if (test == 3) bender.setOwnerUuid(UUID.randomUUID());
                if (test == 4) chest.setInventorySlotContents(0, GTUtility.copyAmount(3, copper));
                boolean ok = test == 5;
                require(source.confirm(load) == ok && !source.confirm(load), "recheck both sections and replay");
                require(
                    count(chest, steel) == (ok ? 0 : 2) && count(chest, copper) == (ok ? 1 : test == 4 ? 3 : 4),
                    "conserve both feeds");
                if (ok) require(
                    ItemStack.areItemStacksEqual(press.getStackInSlot(press.getInputSlot()), steel) && ItemStack
                        .areItemStacksEqual(draw.getStackInSlot(draw.getInputSlot()), GTUtility.copyAmount(3, copper))
                        && root.getCompoundTag(FabricationPreset.KEY)
                            .equals(preset),
                    "physical load, same preset");
                else require(
                    press.getStackInSlot(press.getInputSlot()) == null
                        && draw.getStackInSlot(draw.getInputSlot()) == null,
                    "no partial load");
                chest.setInventorySlotContents(0, copper);
                inlet.setInventorySlotContents(0, null);
                bender.setOwnerUuid(owner.getUniqueID());
                root.setTag(FabricationPreset.KEY, preset.copy());
            }
            System.out.println("GTIE PASS: M1ci upstream 2 orders, 2 steel 3 copper, stale, ownership and replay");
        } finally {
            packet.release();
            bender.setOwnerUuid(owner.getUniqueID());
            root.setTag(FabricationPreset.KEY, preset);
            press.setInventorySlotContents(press.getInputSlot(), null);
            draw.setInventorySlotContents(draw.getInputSlot(), null);
            inlet.setInventorySlotContents(0, null);
            north.setInventorySlotContents(0, plate);
            chest.setInventorySlotContents(0, copper);
            chest.setInventorySlotContents(1, steel);
        }
    }

    private void checkProductionPacket(FabricationPlan page, FabricationPlan route) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            int end = buf.writerIndex();
            FabricationPlan decoded = FabricationPlan.read(buf, owner.dimension);
            require(
                decoded != null && decoded.goalRoute() != null && route.supply.same(decoded.goalRoute().supply),
                "production display");
            StageWork saved = page.goalRoute().supply.processing;
            StageWork actual = decoded.goalRoute().supply.processing;
            require(
                actual != null && actual.press() == saved.press()
                    && actual.mill() == saved.mill()
                    && actual.energy() == saved.energy(),
                "receiving work round trip");
            buf.setIndex(0, end - 1);
            require(FabricationPlan.read(buf, owner.dimension) == null, "missing inlet stock");
            buf.setIndex(0, end);
            buf.writeByte(0);
            require(FabricationPlan.read(buf, owner.dimension) == null, "trailing demand");
            buf.setIndex(0, end);
            buf.setByte(end - 1, 255);
            require(FabricationPlan.read(buf, owner.dimension) == null, "impossible stock");
            buf.clear();
            page.write(buf);
            buf.setByte(13, 1);
            require(FabricationPlan.read(buf, owner.dimension) == null, "missing receiving work tag");
            buf.clear();
            page.write(buf);
            buf.setByte(14, 0);
            require(FabricationPlan.read(buf, owner.dimension) == null, "empty receiving recipe");
            buf.clear();
            buf.writeLong(7)
                .writeByte(1)
                .writeByte(2);
            int id = page == route ? 1 : 2;
            require(FabricationUI.Command.read(page, id, 8, buf) == null, "stale production revision");
            buf.readerIndex(0);
            FabricationUI.Command command = FabricationUI.Command.read(page, id, 7, buf);
            require(
                command != null && !command.saveOnly && command.order.same(route.select(1, 2)),
                "quoted order only");
            if (page.splitSupply()) {
                buf.clear();
                buf.writeLong(7)
                    .writeByte(4)
                    .writeByte(3);
                require(FabricationUI.Command.read(page, 1, 7, buf) == null, "shared debit exceeds the only stack");
                buf.clear();
                page.write(buf);
                // The final 14 bytes describe the destination and its two stock rows.
                buf.setByte(end - 16, page.slot(0) + 1);
                require(
                    FabricationPlan.read(buf, owner.dimension) == null,
                    "shared tag requires identical source slots");
            }
        } finally {
            buf.release();
        }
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
        checkGoals();
        checkPreset();
        checkPool();
        checkSharedPool();
        checkMixed();
        checkLocalLots();
        checkLocalPair();
        checkProduction();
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
