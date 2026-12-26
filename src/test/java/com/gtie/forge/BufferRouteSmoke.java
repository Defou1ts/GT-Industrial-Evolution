package com.gtie.forge;

import static com.gtie.forge.SectionSmoke.count;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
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

/** Two working sections, no collector below the intermediate buffer. */
final class BufferRouteSmoke {

    private static final int CHARGE = 32768;
    private final ToolSmoke.Tester owner;
    private final Pos outPos;
    private final BaseMetaTileEntity out, end;
    private final IInventory inlet, collector;
    private final MTEBasicMachine[] first = new MTEBasicMachine[2], next = new MTEBasicMachine[2];
    private int wireCost;
    private boolean sent;
    private final boolean paired;
    private int plateCost;

    BufferRouteSmoke(WorldServer world, int x, int y, int z, boolean paired) {
        this.paired = paired;
        owner = new ToolSmoke.Tester(world, paired ? "M1g" : "M1f");
        owner.setPosition(x - .5, y + 1, z + 1.5);
        outPos = new Pos(owner.dimension, x - 1, y, z + 1);
        out = SectionSmoke.emptySquare(world, owner, x, y, z, first, false);
        end = SectionSmoke.emptySquare(world, owner, x - 2, y, z + 1, next, true);
        if (paired) next[0].setInventorySlotContents(next[0].getCircuitSlot(), GTUtility.getIntegratedCircuit(2));
        inlet = (IInventory) world.getTileEntity(x - 2, y, z + 1);
        collector = (IInventory) world.getTileEntity(x - 3, y - 1, z + 2);
        IInventory hopper = (IInventory) world.getTileEntity(x, y + 1, z);
        hopper.setInventorySlotContents(0, FabricationSmoke.input(0));
        hopper.setInventorySlotContents(1, GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Copper, 3));
        hopper.markDirty();
    }

    private BufferRoute route() {
        BufferRoute route = BufferRoute.bind(owner, outPos, out);
        require(route != null && route.valid(owner), "adjacent squares");
        return route;
    }

    private FabricationPair pair(TileEntity tile) {
        return FabricationPair.bind(owner, new Pos(owner.dimension, tile.xCoord, tile.yCoord, tile.zCoord), tile);
    }

    void tick(int tick) {
        if (tick == 80) {
            FabricationPair start = pair(owner.worldObj.getTileEntity(outPos.x + 1, outPos.y, outPos.z - 1));
            FabricationPlan plan = start.preview()
                .select(2, 3);
            require(
                plan != null && plan.lanes[1].forecast.isItemEqual(FabricationSmoke.input(1))
                    && plan.lanes[1].forecast.stackSize == 6
                    && start.confirm(plan),
                "make wire and plates");
            wireCost = plan.lanes[1].ticks * plan.lanes[1].rate * 3;
            for (MTEBasicMachine machine : first)
                require(((BaseMetaTileEntity) machine.getBaseMetaTileEntity()).setStoredEU(CHARGE), "supply");
        }
        if (sent || count(out, null) != 8) return;
        sent = true;
        require(
            count(out, FabricationSmoke.input(1)) == 6 && count(out, FabricationSmoke.output(0)) == 2,
            "real source");
        if (paired) {
            checkJointDemand();
            checkPair();
            return;
        }
        checkSharedDemand();
        checkDemand();
        checkTransfer();
        require(
            count(inlet, null) == 2 && count(out, null) == 6 && next[1].getStackInSlot(next[1].getInputSlot()) == null,
            "delivery only");
        BaseMetaTileEntity wiremill = (BaseMetaTileEntity) next[1].getBaseMetaTileEntity();
        FabricationPair finish = pair(wiremill);
        require(
            finish.confirm(
                finish.preview()
                    .select(0, 2))
                && wiremill.setStoredEU(CHARGE),
            "second explicit load");
    }

    private static Selection wires(BufferRoute route) {
        for (BufferOffer.Row row : route.preview().rows)
            if (row.stack.isItemEqual(FabricationSmoke.input(1))) return new Selection(row, 2);
        throw new AssertionError("missing wire choice");
    }

    private static Selection sharedOrder(BufferRoute route) {
        return Selection.shared(wires(route).row, 3, 10);
    }

    private FabricationPlan opening(FabricationPair.Transfer transfer) {
        return receiving(transfer).openingPreview();
    }

    private void checkTransferPreview(ItemStack wire) {
        ToolSmoke.Tester rejoined = new ToolSmoke.Tester((WorldServer) owner.worldObj, owner.getGameProfile());
        rejoined.setPosition(owner.posX, owner.posY, owner.posZ);
        require(FabricationUI.INSTANCE.takeTransfer(rejoined) == null, "no receipt on another session");
        FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
        require(receipt != null && FabricationUI.INSTANCE.takeTransfer(owner) == null, "one receipt");
        FabricationPair firstOpen = pair((TileEntity) inlet);
        firstOpen.transfer = receipt;
        FabricationPlan offered = firstOpen.openingPreview();
        require(
            offered != null && offered.target(0) == 3
                && offered.target(1) == 10
                && offered.initialCycles(0) == 2
                && offered.initialCycles(1) == 3,
            "both transferred targets");
        FabricationPlan defaults = firstOpen.openingPreview();
        require(
            defaults.target(0) == 0 && defaults.target(1) == 0
                && defaults.initialCycles(0) == 1
                && defaults.initialCycles(1) == 1
                && offered.same(defaults),
            "closing consumes suggestion only");
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            offered.write(packet);
            int length = packet.writerIndex();
            FabricationPlan decoded = FabricationPlan.read(packet, owner.dimension);
            require(
                decoded != null && offered.same(decoded)
                    && decoded.target(0) == 3
                    && decoded.target(1) == 10
                    && decoded.initialCycles(0) == 2
                    && decoded.initialCycles(1) == 3,
                "transferred goals sync");
            packet.setIndex(0, length - 1);
            require(FabricationPlan.read(packet, owner.dimension) == null, "missing second goal");
            packet.setIndex(0, length);
            packet.writeByte(1);
            require(FabricationPlan.read(packet, owner.dimension) == null, "extra goal");
            for (int[] goals : new int[][] { { 0, 10 }, { 3, 0 }, { 1, 4 }, { 3, 13 }, { 255, 1 } }) {
                packet.setIndex(0, length - 2);
                packet.writeByte(goals[0])
                    .writeByte(goals[1]);
                require(
                    FabricationPlan.read(packet, owner.dimension) == null,
                    "zero, incomplete or excessive shared batch");
            }
            packet.clear();
            packet.writeLong(91)
                .writeByte(1)
                .writeByte(2);
            FabricationUI.Command adjusted = FabricationUI.Command.read(offered, 1, 91, packet);
            require(
                adjusted != null && !adjusted.saveOnly
                    && adjusted.order.inputs() == 3
                    && adjusted.order.target(0) == 0
                    && adjusted.order.target(1) == 0,
                "editable, no inherited suggestion");
            packet.clear();
            packet.writeLong(91)
                .writeByte(2)
                .writeByte(3)
                .writeByte(3)
                .writeByte(10);
            require(FabricationUI.Command.read(offered, 1, 91, packet) == null, "goals are never sent as authority");
        } finally {
            packet.release();
        }
        FabricationPair fresh = FabricationPair.bind(rejoined, offered.pos, (TileEntity) inlet);
        fresh.transfer = receipt;
        require(
            fresh.openingPreview()
                .target(0) == 0,
            "receipt bound to original player");
        FabricationPair upstream = pair(owner.worldObj.getTileEntity(outPos.x + 1, outPos.y, outPos.z - 1));
        upstream.transfer = receipt;
        FabricationPlan other = upstream.openingPreview();
        require(other == null || other.target(0) == 0, "wrong inlet");
        owner.capabilities.allowEdit = false;
        require(opening(receipt) == null, "edit revoked before preview");
        owner.capabilities.allowEdit = true;
        int circuit = next[0].getCircuitSlot();
        next[0].setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(2));
        FabricationPlan changed = opening(receipt);
        require(changed == null || changed.target(0) == 0, "selector changed");
        next[0].setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(1));
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(6, wire));
        require(
            opening(receipt).target(0) == 0 && !firstOpen.confirm(offered.select(2, 3)) && count(inlet, wire) == 6,
            "stock changed before preview and before approval");
        inlet.setInventorySlotContents(0, null);
        inlet.setInventorySlotContents(4, GTUtility.copyAmount(5, wire));
        require(opening(receipt).target(0) == 0, "input moved");
        inlet.setInventorySlotContents(4, null);
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(5, wire));
        require(count(inlet, null) == 5 && count(out, wire) == 3, "preview cannot spend inputs");
        System.out.println(
            "GTIE PASS: M1p 3+10 targets, 2+3 cycles once, editable, changed stock, selector, session, rights and malformed rejected");
    }

    private void checkSharedDemand() {
        BufferRoute empty = route();
        require(
            empty.preview()
                .accepts(sharedOrder(empty)) && sharedOrder(empty).count == 5,
            "empty shared inlet");
        ItemStack held = GTUtility.copyAmount(2, FabricationSmoke.input(1));
        inlet.setInventorySlotContents(0, held.copy());
        BufferRoute transfer = route();
        BufferOffer.Row row = wires(transfer).row;
        BufferOffer page = transfer.preview();
        require(
            row.combined(2, 4) == 0 && row.combined(7, 17) == -1 && row.combined(3, 10) == 3,
            "round each product then count the stock once");
        Selection plan;
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int index = page.rows.indexOf(row);
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            require(copy != null && copy.accepts(Selection.shared(copy.rows.get(index), 3, 10)), "shared quote");
            packet.setByte(13, 252);
            packet.readerIndex(0);
            BufferOffer older = BufferOffer.read(packet, owner.dimension);
            require(
                older != null && !older.accepts(Selection.shared(older.rows.get(index), 3, 10)),
                "no shared offer in legacy page");
            packet.clear();
            packet.writeLong(42)
                .writeByte(index)
                .writeByte(3)
                .writeByte(10);
            require(page.request(8, 41, packet) == null, "expired shared quote");
            packet.setIndex(0, 10);
            require(page.request(8, 42, packet) == null, "truncated shared order");
            packet.setIndex(0, 11);
            packet.writeByte(3);
            require(page.request(8, 42, packet) == null, "client supplied debit");
            for (int[] edit : new int[][] { { 255, 3, 10 }, { index, 0, 10 }, { index, 3, 0 }, { index, 2, 4 },
                { index, 7, 17 }, { index, 255, 1 } }) {
                packet.setIndex(0, 8);
                packet.writeByte(edit[0])
                    .writeByte(edit[1])
                    .writeByte(edit[2]);
                require(page.request(8, 42, packet) == null, "invalid shared order");
            }
            packet.setIndex(0, 8);
            packet.writeByte(index)
                .writeByte(3)
                .writeByte(10);
            plan = page.request(8, 42, packet);
            require(
                plan != null && plan.shared() && plan.count == 3 && plan.cycles(0) == 2 && plan.cycles(1) == 3,
                "one server debit for two goals");
        } finally {
            packet.release();
        }

        BufferRoute stale = route();
        Selection order = sharedOrder(stale);
        owner.capabilities.allowEdit = false;
        require(!stale.confirm(order), "shared access revoked");
        owner.capabilities.allowEdit = true;
        stale = route();
        order = sharedOrder(stale);
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, held));
        require(!stale.confirm(order) && count(inlet, null) == 1, "shared count changed");
        inlet.setInventorySlotContents(0, held.copy());
        stale = route();
        order = sharedOrder(stale);
        out.setInventorySlotContents(row.from, GTUtility.copyAmount(5, held));
        require(!stale.confirm(order) && count(out, null) == 7, "shared debit changed");
        out.setInventorySlotContents(row.from, row.stack.copy());
        stale = route();
        order = sharedOrder(stale);
        inlet.setInventorySlotContents(12, new ItemStack(Blocks.stone));
        BufferRoute mixed = route();
        require(
            !stale.confirm(order) && !mixed.preview()
                .accepts(sharedOrder(mixed)),
            "mixed inlet cannot split a lot");
        inlet.setInventorySlotContents(12, null);
        for (MTEBasicMachine machine : next) {
            stale = route();
            order = sharedOrder(stale);
            machine.setInventorySlotContents(machine.getCircuitSlot(), GTUtility.getIntegratedCircuit(2));
            require(!stale.confirm(order), "shared selector changed");
            machine.setInventorySlotContents(machine.getCircuitSlot(), GTUtility.getIntegratedCircuit(1));
        }
        stale = route();
        order = sharedOrder(stale);
        for (int i = 1; i < 27; i++) end.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
        BufferRoute tight = route();
        require(
            !stale.confirm(order) && !tight.preview()
                .accepts(sharedOrder(tight)) && count(inlet, null) == 2 && count(out, null) == 8,
            "competing shared outputs");
        for (int i = 1; i < 27; i++) end.setInventorySlotContents(i, null);

        require(FabricationUI.INSTANCE.takeTransfer(owner) == null, "failed transfers have no suggestion");
        require(
            transfer.confirm(plan) && !transfer.confirm(plan) && count(inlet, held) == 5 && count(out, held) == 3,
            "single shared top-up");
        for (MTEBasicMachine machine : next) require(
            machine.getStackInSlot(machine.getInputSlot()) == null && machine.getBaseMetaTileEntity()
                .getStoredEU() == 0,
            "no implicit load");
        checkTransferPreview(held);
        FabricationPlan load = pair((TileEntity) inlet).preview()
            .select(2, 3);
        require(
            load != null && load.shared()
                && load.inputs() == 5
                && load.lanes[0].forecast.stackSize == 4
                && load.lanes[0].forecast
                    .isItemEqual(GTOreDictUnificator.get(OrePrefixes.springSmall, Materials.Copper, 1))
                && load.lanes[1].forecast.stackSize == 12
                && load.lanes[1].forecast.isItemEqual(FabricationSmoke.output(1)),
            "shared load available");
        checkPresetSupply(row);
        System.out.println(
            "GTIE PASS: M1o 2+3 shared, 4+12 forecast, denied, stale, malformed, competing and replay rejected");
        inlet.setInventorySlotContents(0, null);
        out.setInventorySlotContents(row.from, row.stack.copy());
    }

    private void checkPresetPacket(BufferOffer page) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int endIndex = packet.writerIndex();
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            require(
                copy != null && copy.preset != null
                    && copy.preset.row.same(page.preset.row)
                    && copy.preset.count == 3
                    && copy.preset.wanted == 4
                    && copy.preset.otherWanted == 12,
                "preset quote");
            for (int i = endIndex - 3; i < endIndex; i++) {
                byte original = packet.getByte(i);
                packet.setByte(i, i == endIndex - 3 ? 255 : 0);
                packet.readerIndex(0);
                require(BufferOffer.read(packet, owner.dimension) == null, "invalid preset index or cycles");
                packet.setByte(i, original);
            }
            packet.setIndex(0, endIndex - 1);
            require(BufferOffer.read(packet, owner.dimension) == null, "partial preset");
            packet.clear();
            packet.writeLong(42);
            require(page.request(9, 41, packet) == null, "expired preset");
            packet.readerIndex(0);
            require(page.request(9, 42, packet) == page.preset, "server-owned choice");
            packet.readerIndex(0);
            packet.writeByte(1);
            require(page.request(9, 42, packet) == null, "no extra quantities");
        } finally {
            packet.release();
        }
    }

    private void checkPresetSupply(BufferOffer.Row row) {
        FabricationPair setup = pair((TileEntity) inlet);
        require(
            setup.submit(
                setup.preview()
                    .select(1, 2),
                true),
            "save smaller batch");
        NBTTagCompound personal = owner.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        NBTTagCompound smaller = personal.getCompoundTag(FabricationPreset.KEY);
        setup = pair((TileEntity) inlet);
        require(
            setup.submit(
                setup.preview()
                    .select(2, 3),
                true),
            "save actual shared batch");
        NBTTagCompound original = personal.getCompoundTag(FabricationPreset.KEY);
        BufferOffer covered = route().preview();
        require(
            covered.preset != null && covered.preset.count == 0 && !covered.accepts(covered.preset),
            "no transfer for a full batch");

        inlet.setInventorySlotContents(0, GTUtility.copyAmount(2, row.stack));
        out.setInventorySlotContents(row.from, GTUtility.copyAmount(1, row.stack));
        require(route().preview().preset == null, "insufficient supply");
        out.setInventorySlotContents(row.from, row.stack.copy());
        BufferRoute transfer = route();
        BufferOffer page = transfer.preview();
        Selection repeat = page.preset;
        require(
            repeat != null && repeat.row.same(row)
                && repeat.count == 3
                && repeat.cycles(0) == 2
                && repeat.cycles(1) == 3
                && page.accepts(repeat),
            "find shared copper batch");
        checkPresetPacket(page);

        NBTTagCompound moved = (NBTTagCompound) original.copy();
        moved.setInteger("x", moved.getInteger("x") + 1);
        NBTTagCompound foreign = (NBTTagCompound) original.copy();
        foreign.setString(
            "owner",
            UUID.randomUUID()
                .toString());
        for (NBTTagCompound changed : new NBTTagCompound[] { moved, foreign, smaller }) {
            BufferRoute stale = route();
            Selection choice = stale.preview().preset;
            personal.setTag(FabricationPreset.KEY, changed);
            require(choice != null && !stale.confirm(choice), "preset changed before transfer");
            Selection fresh = route().preview().preset;
            require(changed == smaller ? fresh != null && fresh.count == 1 : fresh == null, "only current preset");
            personal.setTag(FabricationPreset.KEY, original);
        }
        BufferRoute stale = route();
        Selection choice = stale.preview().preset;
        owner.capabilities.allowEdit = false;
        require(!stale.confirm(choice), "preset rights revoked");
        owner.capabilities.allowEdit = true;
        stale = route();
        choice = stale.preview().preset;
        next[0].setInventorySlotContents(next[0].getCircuitSlot(), GTUtility.getIntegratedCircuit(2));
        require(!stale.confirm(choice) && route().preview().preset == null, "preset circuit changed");
        next[0].setInventorySlotContents(next[0].getCircuitSlot(), GTUtility.getIntegratedCircuit(1));
        stale = route();
        choice = stale.preview().preset;
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, row.stack));
        require(!stale.confirm(choice) && count(inlet, null) == 1, "preset stock changed");
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(2, row.stack));
        stale = route();
        choice = stale.preview().preset;
        for (int i = 1; i < 27; i++) end.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
        require(!stale.confirm(choice) && route().preview().preset == null, "preset output conflict");
        for (int i = 1; i < 27; i++) end.setInventorySlotContents(i, null);
        require(
            count(out, null) == 8 && count(inlet, null) == 2 && FabricationUI.INSTANCE.takeTransfer(owner) == null,
            "denials leave inventories and receipt untouched");
        require(
            transfer.confirm(repeat) && !transfer.confirm(repeat)
                && count(inlet, row.stack) == 5
                && count(out, row.stack) == 3
                && count(out, null) == 5,
            "preset debit once");
        FabricationPlan review = opening(FabricationUI.INSTANCE.takeTransfer(owner));
        require(
            review != null && review.target(0) == 4
                && review.target(1) == 12
                && review.initialCycles(0) == 2
                && review.initialCycles(1) == 3,
            "review before loading");
        for (MTEBasicMachine machine : next) require(
            machine.getStackInSlot(machine.getInputSlot()) == null && machine.getBaseMetaTileEntity()
                .getStoredEU() == 0,
            "no preset autoload");
        personal.removeTag(FabricationPreset.KEY);
        System.out.println(
            "GTIE PASS: M1q preset 2+3 moves 3 once, review 4+12, stale, denied, replaced, malformed and conflict rejected");
    }

    private void checkDemand() {
        ItemStack unit = GTUtility.copyAmount(1, FabricationSmoke.input(1));
        inlet.setInventorySlotContents(0, unit.copy());
        BufferRoute transfer = route();
        BufferOffer.Row row = wires(transfer).row;
        BufferOffer page = transfer.preview();
        require(
            row.shortfall(1, 10) == 2 && row.shortfall(1, 4) == 0 && row.shortfall(1, 29) == -1,
            "three whole cycles less the inlet stock");
        Selection order;
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            int index = page.rows.indexOf(row);
            require(
                copy != null && copy.rows.get(index)
                    .shortfall(1, 10) == 2 && copy.rows.get(index).recipes[1].same(row.recipes[1]),
                "downstream quote");
            packet.setIndex(0, packet.writerIndex() - 1);
            require(BufferOffer.read(packet, owner.dimension) == null, "incomplete quote");
            packet.clear();
            packet.writeLong(42)
                .writeByte(index)
                .writeByte(1)
                .writeByte(10);
            require(page.request(6, 41, packet) == null, "stale window");
            packet.setIndex(0, 10);
            require(page.request(6, 42, packet) == null, "missing goal");
            packet.setIndex(0, 11);
            packet.writeByte(2);
            require(page.request(6, 42, packet) == null, "client supplied quantity");
            packet.setIndex(0, 11);
            packet.setByte(9, 2);
            require(page.request(6, 42, packet) == null, "unknown machine");
            packet.setByte(9, 1);
            for (int target : new int[] { 0, 4, 29, 255 }) {
                packet.readerIndex(0);
                packet.setByte(10, target);
                require(page.request(6, 42, packet) == null, "covered or impossible");
            }
            packet.readerIndex(0);
            packet.setByte(10, 10);
            order = page.request(6, 42, packet);
            require(order != null && order.count == 2 && order.row == row, "server shortfall");
        } finally {
            packet.release();
        }

        BufferRoute stale = route();
        Selection attempt = Selection.supply(wires(stale).row, 1, 10);
        out.setInventorySlotContents(row.from, GTUtility.copyAmount(5, unit));
        require(!stale.confirm(attempt) && count(out, null) == 7 && count(inlet, null) == 1, "source changed");
        out.setInventorySlotContents(row.from, row.stack.copy());
        stale = route();
        attempt = Selection.supply(wires(stale).row, 1, 10);
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(2, unit));
        require(!stale.confirm(attempt) && count(inlet, null) == 2, "inlet changed");
        inlet.setInventorySlotContents(0, unit.copy());
        stale = route();
        attempt = Selection.supply(wires(stale).row, 1, 10);
        inlet.setInventorySlotContents(12, unit.copy());
        require(!stale.confirm(attempt) && wires(route()).row.firstMachine() < 0, "split stock");
        inlet.setInventorySlotContents(12, null);

        stale = route();
        attempt = Selection.supply(wires(stale).row, 1, 10);
        int slot = next[1].getCircuitSlot();
        ItemStack selector = next[1].getStackInSlot(slot)
            .copy();
        next[1].setInventorySlotContents(slot, GTUtility.getIntegratedCircuit(2));
        require(!stale.confirm(attempt), "different selector");
        next[1].setInventorySlotContents(slot, selector);
        stale = route();
        attempt = Selection.supply(wires(stale).row, 1, 10);
        owner.capabilities.allowEdit = false;
        require(!stale.confirm(attempt), "edit revoked");
        owner.capabilities.allowEdit = true;
        stale = route();
        attempt = Selection.supply(wires(stale).row, 1, 10);
        for (int i = 0; i < 27; i++) end.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
        require(!stale.confirm(attempt) && count(out, null) == 8 && count(inlet, null) == 1, "outlet filled");
        for (int i = 0; i < 27; i++) end.setInventorySlotContents(i, null);

        BaseMetaTileEntity host = (BaseMetaTileEntity) next[1].getBaseMetaTileEntity();
        long before = host.getStoredEU();
        require(
            transfer.confirm(order) && !transfer.confirm(order)
                && count(out, unit) == 4
                && count(inlet, unit) == 3
                && next[1].getStackInSlot(next[1].getInputSlot()) == null
                && host.getStoredEU() == before,
            "one transfer without loading or EU");
        checkSingleGoal(host, unit);
        System.out
            .println("GTIE PASS: M1m 10 to 12, one held plus two transferred once, stale, denied and full rejected");
        // Restore the independent manual-transfer fixture.
        inlet.setInventorySlotContents(0, null);
        out.setInventorySlotContents(row.from, row.stack.copy());
    }

    private void checkSingleGoal(BaseMetaTileEntity host, ItemStack unit) {
        FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
        require(receipt != null && FabricationUI.INSTANCE.takeTransfer(owner) == null, "one single-machine receipt");
        FabricationPair mill = pair(host);
        mill.transfer = receipt;
        FabricationPlan page = mill.openingPreview();
        require(page.goalRoute() == page && page.target(1) == 10 && page.target(0) == 0, "one machine, one goal");
        require(
            mill.openingPreview()
                .goalRoute() == null,
            "dismiss consumes suggestion");
        FabricationPlan order = page.select(0, 3);
        require(
            order.inputs() == 3 && order.lanes[1].forecast.stackSize == 12 && order.goalRoute() == null,
            "wire order");
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int size = packet.writerIndex();
            FabricationPlan copy = FabricationPlan.read(packet, owner.dimension);
            require(copy.same(page) && copy.target(1) == 10, "single roundtrip");
            packet.setIndex(0, size - 1);
            require(FabricationPlan.read(packet, owner.dimension) == null, "missing target");
            for (int bad : new int[] { 0, 8, 13, 255 }) {
                packet.setIndex(0, size);
                packet.setByte(size - 1, bad);
                require(FabricationPlan.read(packet, owner.dimension) == null, "goal must match transferred cycles");
            }
            packet.setIndex(0, size);
            packet.setByte(size - 1, 10);
            packet.setByte(size - 2, 1);
            require(FabricationPlan.read(packet, owner.dimension) == null, "unexpected source");
            packet.clear();
            packet.writeLong(73)
                .writeByte(3);
            require(FabricationUI.Command.read(page, 1, 73, packet).order.same(order), "only approved cycles");
            packet.readerIndex(0);
            packet.writeByte(10);
            require(FabricationUI.Command.read(page, 1, 73, packet) == null, "no client goal");
        } finally {
            packet.release();
        }
        FabricationPair wrong = pair((TileEntity) next[0].getBaseMetaTileEntity());
        wrong.transfer = receipt;
        FabricationPlan bend = wrong.openingPreview();
        require(bend == null || bend.goalRoute() == null, "other machine");
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(4, unit));
        mill.transfer = receipt;
        require(
            mill.openingPreview()
                .goalRoute() == null && !mill.confirm(order),
            "changed stock");
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(3, unit));
        require(!mill.confirm(order), "no replay");
        mill = pair(host);
        mill.transfer = receipt;
        require(
            mill.openingPreview()
                .goalRoute() != null,
            "fresh matching quote");
        owner.capabilities.allowEdit = false;
        try {
            require(!mill.confirm(order), "single rights revoked");
        } finally {
            owner.capabilities.allowEdit = true;
        }
        require(count(inlet, unit) == 3 && !mill.confirm(order), "no implicit load");
        System.out.println("GTIE PASS: M1v goal 10 to 12, no loading on stale stock, lost rights or replay");
    }

    private void checkTransfer() {
        BufferRoute route = route();
        BufferOffer page = route.preview();
        require(page.rows.size() == 2 && page.target.x == outPos.x - 1, "two materials and exact destination");
        Selection selected = wires(route);
        int slot = selected.row.from;
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            BufferOffer read = BufferOffer.read(packet, owner.dimension);
            require(
                read != null && page.target.equals(read.target)
                    && read.rows.size() == 2
                    && read.rows.get(0)
                        .same(page.rows.get(0))
                    && read.rows.get(1)
                        .same(page.rows.get(1)),
                "page");
            packet.clear();
            packet.writeLong(42)
                .writeByte(page.rows.indexOf(selected.row))
                .writeByte(2);
            require(page.request(1, 42, packet).row == selected.row, "server row only");
            packet.setIndex(0, 10);
            require(page.request(1, 41, packet) == null, "expired window");
            packet.setIndex(0, 10);
            packet.setByte(9, 7);
            require(page.request(1, 42, packet) == null, "overdraw");
        } finally {
            packet.release();
        }

        BufferRoute denied = route();
        Selection request = wires(denied);
        end.setOwnerUuid(UUID.randomUUID());
        require(!denied.confirm(request), "revoked participant");
        end.setOwnerUuid(owner.getUniqueID());

        BufferRoute stale = route();
        request = wires(stale);
        ItemStack original = out.getStackInSlot(slot)
            .copy();
        ItemStack tagged = original.copy();
        tagged.setTagCompound(new NBTTagCompound());
        out.setInventorySlotContents(slot, tagged);
        require(
            !stale.confirm(request) && count(inlet, null) == 0
                && out.getStackInSlot(slot)
                    .hasTagCompound(),
            "changed tags");
        out.setInventorySlotContents(slot, original);
        BufferRoute blocked = route();
        request = wires(blocked);
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(63, original));
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(64, FabricationSmoke.input(0)));
        require(!blocked.confirm(request) && count(inlet, null) == 127 && count(out, null) == 8, "lost room");
        BufferRoute tight = route();
        Selection partial = wires(tight);
        require(partial.row.limit() == 1 && !tight.confirm(partial), "no silent truncation");
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(64, original));
        require(route().preview() == null, "both active stacks full");
        inlet.setInventorySlotContents(0, null);
        inlet.setInventorySlotContents(1, null);
        require(route.confirm(selected) && !route.confirm(selected), "one approval");
    }

    private static Selection both(BufferRoute route) {
        BufferOffer offer = route.preview();
        BufferOffer.Row wire = wires(route).row;
        BufferOffer.Row steel = offer.rows.get(0) == wire ? offer.rows.get(1) : offer.rows.get(0);
        return new Selection(steel, 2, wire, 2);
    }

    private static Selection demand(BufferRoute route) {
        Selection materials = both(route);
        return Selection.supply(materials.row, 0, 1, materials.second, 10);
    }

    private void checkJointDemand() {
        ItemStack plate = GTUtility.copyAmount(1, FabricationSmoke.output(0));
        ItemStack wire = GTUtility.copyAmount(1, FabricationSmoke.input(1));
        inlet.setInventorySlotContents(0, plate.copy());
        inlet.setInventorySlotContents(1, wire.copy());
        BufferRoute transfer = route();
        BufferOffer page = transfer.preview();
        Selection plan = demand(transfer);
        require(plan.count == 1 && plan.extra == 2 && page.accepts(plan), "joint shortfalls");
        int a = page.rows.indexOf(plan.row), b = page.rows.indexOf(plan.second);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            BufferOffer read = BufferOffer.read(packet, owner.dimension);
            require(
                read != null && read.accepts(Selection.supply(read.rows.get(b), 1, 10, read.rows.get(a), 1)),
                "reverse assignment after sync");
            int length = packet.writerIndex();
            packet.setIndex(0, length - 1);
            require(BufferOffer.read(packet, owner.dimension) == null, "incomplete output data");
            packet.clear();
            packet.writeLong(42)
                .writeByte(a)
                .writeByte(0)
                .writeByte(1)
                .writeByte(b)
                .writeByte(10);
            require(page.request(7, 43, packet) == null, "pair expired");
            packet.setIndex(0, 12);
            require(page.request(7, 42, packet) == null, "missing second output");
            packet.setIndex(0, 13);
            packet.writeByte(2);
            require(page.request(7, 42, packet) == null, "trailing quantity");
            for (int[] edit : new int[][] { { 8, 255, a }, { 9, 2, 0 }, { 10, 0, 1 }, { 11, a, b }, { 12, 29, 10 } }) {
                packet.setIndex(0, 13);
                packet.setByte(edit[0], edit[1]);
                require(page.request(7, 42, packet) == null, "bad joint request");
                packet.setByte(edit[0], edit[2]);
            }
            packet.readerIndex(0);
            plan = page.request(7, 42, packet);
            require(plan != null && plan.joint() && plan.count == 1 && plan.extra == 2, "paired goals decoded");
        } finally {
            packet.release();
        }

        BufferRoute stale = route();
        Selection order = demand(stale);
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(2, wire));
        require(!stale.confirm(order) && count(inlet, null) == 3 && count(out, null) == 8, "wire inlet changed");
        inlet.setInventorySlotContents(1, wire.copy());
        stale = route();
        order = demand(stale);
        out.setInventorySlotContents(plan.second.from, GTUtility.copyAmount(5, wire));
        require(!stale.confirm(order) && count(inlet, null) == 2 && count(out, null) == 7, "wire source changed");
        out.setInventorySlotContents(plan.second.from, plan.second.stack.copy());
        stale = route();
        order = demand(stale);
        int circuit = next[0].getCircuitSlot();
        next[0].setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(1));
        require(!stale.confirm(order), "joint recipe changed");
        next[0].setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(2));
        stale = route();
        order = demand(stale);
        owner.capabilities.allowEdit = false;
        require(!stale.confirm(order), "joint authorization");
        owner.capabilities.allowEdit = true;

        stale = route();
        order = demand(stale);
        for (int i = 1; i < 27; i++) end.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
        BufferRoute tight = route();
        Selection competing = demand(tight);
        require(
            competing.count == 1 && competing.extra == 2
                && !tight.preview()
                    .accepts(competing)
                && !stale.confirm(order)
                && count(inlet, null) == 2
                && count(out, null) == 8,
            "one slot cannot serve both");
        end.setInventorySlotContents(26, GTUtility.copyAmount(56, FabricationSmoke.output(1)));
        tight = route();
        competing = demand(tight);
        require(
            !tight.preview()
                .accepts(competing) && tight.preview()
                    .accepts(Selection.supply(competing.row, 0, 1, competing.second, 8)),
            "spare slot accepts two wire cycles, not three");
        for (int i = 1; i < 27; i++) end.setInventorySlotContents(i, null);

        require(
            transfer.confirm(plan) && !transfer.confirm(plan)
                && count(out, plate) == 1
                && count(out, wire) == 4
                && count(inlet, plate) == 2
                && count(inlet, wire) == 3,
            "joint transfer once");
        checkManualGoals(10, 3);
        for (MTEBasicMachine machine : next) require(
            machine.getStackInSlot(machine.getInputSlot()) == null && machine.getBaseMetaTileEntity()
                .getStoredEU() == 0,
            "no automatic processing");
        BufferRoute covered = route();
        Selection none = demand(covered);
        require(
            !covered.preview()
                .accepts(none) && none.total() == 0,
            "both demands covered");
        Selection more = Selection.supply(none.second, 1, 13, none.row, 1);
        require(
            more.count == 1 && more.extra == 0
                && covered.confirm(more)
                && count(out, plate) == 1
                && count(out, wire) == 3
                && count(inlet, plate) == 2
                && count(inlet, wire) == 4,
            "covered plate stays untouched");
        checkManualGoals(13, 4);
        System.out.println("GTIE PASS: M1u manual 1+10 and reverse 13+1, rounded, stale, rights and replay");
        System.out.println("GTIE PASS: M1n joint 1+2, competing slots, stale, denied, replay and covered input");
        checkManualInlet(plan);
        checkPairedPreset(plan);
        // Return the independent M1g fixture to its original balances.
        out.setInventorySlotContents(plan.row.from, plan.row.stack.copy());
        out.setInventorySlotContents(plan.second.from, plan.second.stack.copy());
        inlet.setInventorySlotContents(0, null);
        inlet.setInventorySlotContents(1, null);
    }

    private Selection inletRequest(BufferOffer page) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int length = packet.writerIndex();
            BufferOffer read = BufferOffer.read(packet, owner.dimension);
            require(
                read != null && read.preset == null
                    && read.rows.size() == 1
                    && read.held()
                        .same(page.held())
                    && read.held()
                        .limit() == 0
                    && read.withHeld(read.rows.get(0)) == 1,
                "manual inlet credit round trip");
            packet.setIndex(0, length - 1);
            require(BufferOffer.read(packet, owner.dimension) == null, "truncated credit");
            packet.setIndex(0, length);
            packet.writeByte(1);
            require(BufferOffer.read(packet, owner.dimension) == null, "trailing credit");
            packet.clear();
            packet.writeLong(41)
                .writeByte(0)
                .writeByte(1)
                .writeByte(10)
                .writeByte(1);
            require(page.request(10, 42, packet) == null, "revision mismatch");
            packet.setIndex(0, 11);
            require(page.request(10, 41, packet) == null, "missing target");
            packet.setIndex(0, 12);
            packet.writeByte(1);
            require(page.request(10, 41, packet) == null, "injected transfer amount");
            for (int[] edit : new int[][] { { 8, 1 }, { 9, 2 }, { 10, 0 }, { 10, 4 }, { 10, 21 }, { 11, 0 },
                { 11, 3 } }) {
                packet.setIndex(0, 12);
                int value = packet.getUnsignedByte(edit[0]);
                packet.setByte(edit[0], edit[1]);
                require(page.request(10, 41, packet) == null, "unquoted goal, no shortfall or wrong source");
                packet.setByte(edit[0], value);
            }
            packet.setIndex(0, 12);
            return page.request(10, 41, packet);
        } finally {
            packet.release();
        }
    }

    private void checkManualInlet(Selection materials) {
        int a = materials.row.from, b = materials.second.from;
        ItemStack plates = materials.row.stack, wires = materials.second.stack;
        ItemStack left = out.getStackInSlot(a), right = out.getStackInSlot(b);
        ItemStack first = inlet.getStackInSlot(0), second = inlet.getStackInSlot(1);
        try {
            out.setInventorySlotContents(a, null);
            out.setInventorySlotContents(b, GTUtility.copyAmount(4, wires));
            ItemStack held = GTUtility.copyAmount(4, plates);
            inlet.setInventorySlotContents(0, held);
            inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, wires));
            BufferRoute transfer = route();
            BufferOffer page = transfer.preview();
            Selection order = inletRequest(page);
            require(
                order != null && order.count == 2 && order.extra == 0 && !page.accepts(new Selection(page.held(), 1)),
                "held stack cannot be moved");
            BufferRoute stale = route();
            BufferOffer old = stale.preview();
            Selection request = Selection.supply(old.rows.get(0), 1, 10, old.held(), 1);
            held.stackSize = 1;
            require(
                !stale.confirm(request) && route().preview()
                    .held() == null,
                "missing covered material");
            held.stackSize = 4;
            inlet.setInventorySlotContents(2, plates.copy());
            require(
                route().preview()
                    .held() == null,
                "ambiguous inlet credit");
            inlet.setInventorySlotContents(2, null);
            BufferRoute denied = route();
            old = denied.preview();
            request = Selection.supply(old.rows.get(0), 1, 10, old.held(), 1);
            owner.capabilities.allowEdit = false;
            try {
                require(!denied.confirm(request), "revoked inlet access");
            } finally {
                owner.capabilities.allowEdit = true;
            }
            require(
                count(out, wires) == 4 && count(inlet, wires) == 1
                    && transfer.confirm(order)
                    && !transfer.confirm(order)
                    && count(out, wires) == 2
                    && count(inlet, wires) == 3
                    && inlet.getStackInSlot(0) == held
                    && held.stackSize == 4,
                "move only two wires once");
            checkInletReceipt();
            out.setInventorySlotContents(b, null);
            out.setInventorySlotContents(a, GTUtility.copyAmount(2, plates));
            inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, plates));
            held = GTUtility.copyAmount(64, wires);
            inlet.setInventorySlotContents(1, held);
            transfer = route();
            page = transfer.preview();
            require(page.held() != null && page.held().stored == 64, "full stack remains usable");
            order = Selection.supply(page.rows.get(0), 0, 1, page.held(), 10);
            require(
                order.count == 1 && order.extra == 0
                    && transfer.confirm(order)
                    && count(out, plates) == 1
                    && count(inlet, plates) == 2
                    && inlet.getStackInSlot(1) == held
                    && held.stackSize == 64,
                "move only one plate");
            checkInletReceipt();
        } finally {
            out.setInventorySlotContents(a, left);
            out.setInventorySlotContents(b, right);
            inlet.setInventorySlotContents(0, first);
            inlet.setInventorySlotContents(1, second);
        }
        System.out.println("GTIE PASS: M1w manual inlet both ways, full stack, stale, denied, malformed and replay");
    }

    private void checkInletReceipt() {
        FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
        require(receipt != null && FabricationUI.INSTANCE.takeTransfer(owner) == null, "one inlet receipt");
        FabricationPlan proposal = opening(receipt).goalRoute();
        require(
            proposal != null && proposal.target(0) == 1
                && proposal.target(1) == 10
                && proposal.select(1, 3)
                    .inputs() == 5,
            "load remains a separate proposal");
    }

    private void checkManualGoals(int wires, int cycles) {
        FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
        require(receipt != null && FabricationUI.INSTANCE.takeTransfer(owner) == null, "one manual proposal");
        FabricationPair section = receiving(receipt);
        FabricationPlan page = section.openingPreview();
        FabricationPlan route = page.goalRoute();
        require(
            route != null && !section.preset(page)
                .fromTransfer(),
            "independent from saved recipes");
        FabricationPlan order = route.select(1, cycles);
        require(order.inputs() == 2 + cycles && order.lanes[1].forecast.stackSize == 4 * cycles, "rounded loads");
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int size = packet.writerIndex();
            FabricationPlan copy = FabricationPlan.read(packet, owner.dimension);
            FabricationPlan selected = copy.goalRoute();
            require(
                selected.target(0) == 1 && selected.target(1) == wires
                    && selected.select(1, cycles)
                        .same(order),
                "targets in machine order");
            packet.setIndex(0, size - 1);
            require(FabricationPlan.read(packet, owner.dimension) == null, "truncated goals");
            packet.setIndex(0, size);
            packet.setByte(size - 1, 0);
            require(FabricationPlan.read(packet, owner.dimension) == null, "empty second goal");
            packet.setIndex(0, size);
            packet.setByte(size - 1, 4 * cycles + 1);
            require(FabricationPlan.read(packet, owner.dimension) == null, "over budget");
            packet.clear();
            packet.writeLong(77)
                .writeByte(1)
                .writeByte(cycles);
            int id = route == page ? 1 : 2;
            FabricationUI.Command command = FabricationUI.Command.read(page, id, 77, packet);
            require(
                command != null && !command.saveOnly && command.order.same(order) && command.order.goalRoute() == null,
                "only cycles approved");
            packet.readerIndex(0);
            packet.writeByte(wires);
            require(FabricationUI.Command.read(page, id, 77, packet) == null, "no untrusted quantities");
        } finally {
            packet.release();
        }
        ItemStack feed = inlet.getStackInSlot(0);
        feed.stackSize++;
        require(opening(receipt).goalRoute() == null && !section.confirm(order), "changed covered input");
        feed.stackSize--;
        require(!section.confirm(order), "no stale replay");
        section = receiving(receipt);
        require(
            section.openingPreview()
                .goalRoute() != null,
            "matching copy");
        owner.capabilities.allowEdit = false;
        try {
            require(!section.confirm(order), "revoked access");
        } finally {
            owner.capabilities.allowEdit = true;
        }
        require(count(inlet, null) == 2 + cycles && !section.confirm(order), "denial preserved inputs");
    }

    private void pairedPacket(BufferOffer page) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int size = packet.writerIndex();
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            require(
                copy != null && copy.preset != null
                    && copy.preset.joint()
                    && copy.preset.row.same(page.preset.row)
                    && copy.preset.second.same(page.preset.second)
                    && copy.preset.count == page.preset.count
                    && copy.preset.extra == page.preset.extra
                    && copy.preset.wanted == 1
                    && copy.preset.otherWanted == 12
                    && copy.singleStack == page.singleStack,
                "two preset rows round trip");
            for (int offset = 4; offset > 0; offset--) {
                int index = size - offset;
                int before = packet.getUnsignedByte(index);
                packet.setByte(index, offset == 4 ? 255 : offset == 3 ? packet.getUnsignedByte(size - 4) : 0);
                packet.readerIndex(0);
                require(BufferOffer.read(packet, owner.dimension) == null, "unquoted, duplicate or zero preset row");
                packet.setByte(index, before);
            }
            packet.setIndex(0, size - 1);
            require(BufferOffer.read(packet, owner.dimension) == null, "short preset pair");
            packet.clear();
            packet.writeLong(52);
            require(page.request(9, 51, packet) == null, "expired pair");
            packet.readerIndex(0);
            require(page.request(9, 52, packet) == page.preset, "approve quoted pair");
            packet.readerIndex(0);
            packet.writeByte(1);
            require(page.request(9, 52, packet) == null, "no extra material");
        } finally {
            packet.release();
        }
    }

    private void checkPairedPreset(Selection materials) {
        FabricationPair setup = pair((TileEntity) inlet);
        require(
            setup.submit(
                setup.preview()
                    .select(1, 3),
                true),
            "save paired cycles");
        NBTTagCompound personal = owner.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        NBTTagCompound original = personal.getCompoundTag(FabricationPreset.KEY);
        BufferOffer covered = route().preview();
        require(
            covered.preset != null && covered.preset.total() == 0 && !covered.accepts(covered.preset),
            "already supplied pair");

        ItemStack plates = materials.row.stack, wires = materials.second.stack;
        int a = materials.row.from, b = materials.second.from;
        out.setInventorySlotContents(a, wires.copy());
        out.setInventorySlotContents(b, plates.copy());
        inlet.setInventorySlotContents(0, null);
        inlet.setInventorySlotContents(1, null);
        BufferOffer empty = route().preview();
        require(
            empty.preset != null && empty.preset.count == 2
                && empty.preset.extra == 3
                && empty.secondSlot(empty.preset.row, empty.preset.second) == 1,
            "empty paired inlet");
        pairedPacket(empty);
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
        pairedPacket(route().preview());
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, plates));
        BufferRoute transfer = route();
        BufferOffer page = transfer.preview();
        Selection order = page.preset;
        require(
            order != null && order.joint()
                && order.row.from == b
                && order.row.to == 1
                && order.second.from == a
                && order.second.to == 0
                && order.count == 1
                && order.extra == 2
                && order.cycles(0) == 1
                && order.cycles(1) == 3,
            "both inventories reversed");
        pairedPacket(page);

        BufferRoute stale = route();
        Selection old = stale.preview().preset;
        personal.removeTag(FabricationPreset.KEY);
        require(!stale.confirm(old) && route().preview().preset == null, "preset removed");
        personal.setTag(FabricationPreset.KEY, original);
        stale = route();
        old = stale.preview().preset;
        owner.capabilities.allowEdit = false;
        require(!stale.confirm(old), "paired preset revoked");
        owner.capabilities.allowEdit = true;
        stale = route();
        old = stale.preview().preset;
        int circuit = next[0].getCircuitSlot();
        next[0].setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(1));
        require(!stale.confirm(old) && route().preview().preset == null, "paired preset selector");
        next[0].setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(2));
        stale = route();
        old = stale.preview().preset;
        out.setInventorySlotContents(a, GTUtility.copyAmount(1, wires));
        require(
            !stale.confirm(old) && route().preview().preset == null && count(out, plates) == 2,
            "short second source keeps first");
        out.setInventorySlotContents(a, wires.copy());
        stale = route();
        old = stale.preview().preset;
        for (int i = 1; i < 27; i++) end.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
        require(!stale.confirm(old) && route().preview().preset == null, "paired preset needs separate outputs");
        for (int i = 1; i < 27; i++) end.setInventorySlotContents(i, null);
        require(
            count(out, null) == 8 && count(inlet, null) == 2
                && transfer.confirm(order)
                && !transfer.confirm(order)
                && count(out, plates) == 1
                && count(out, wires) == 4
                && count(inlet, plates) == 2
                && count(inlet, wires) == 3,
            "one paired debit");
        checkSuppliedLoad(0);
        FabricationPlan load = pair((TileEntity) inlet).preview();
        require(load != null && load.select(1, 3) != null && count(inlet, null) == 5, "paired load waits for approval");
        for (MTEBasicMachine machine : next) require(
            machine.getStackInSlot(machine.getInputSlot()) == null && machine.getBaseMetaTileEntity()
                .getStoredEU() == 0,
            "no implicit paired load");

        inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
        stale = route();
        old = stale.preview().preset;
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(3, plates));
        require(!stale.confirm(old) && count(out, wires) == 4, "covered row changed");
        BufferRoute partial = route();
        Selection topUp = partial.preview().preset;
        require(
            topUp != null && topUp.count == 0
                && topUp.extra == 2
                && partial.confirm(topUp)
                && count(out, plates) == 1
                && count(inlet, plates) == 3
                && count(out, wires) == 2
                && count(inlet, wires) == 3,
            "covered surplus preserved");
        checkInletPreset(a, b, wires, plates);
        personal.removeTag(FabricationPreset.KEY);
        System.out.println(
            "GTIE PASS: M1r paired preset 1+2, reversed slots, covered surplus, separate load, stale and replay rejected");
    }

    private void checkInletPreset(int wireSlot, int plateSlot, ItemStack wires, ItemStack plates) {
        // The previous check left two wires and one plate upstream, one covered stack per lane below.
        out.setInventorySlotContents(plateSlot, null);
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(1, wires));
        BufferRoute pending = route();
        BufferOffer offer = pending.preview();
        Selection order = offer.preset;
        require(
            offer.usesInletStock() && offer.rows.size() == 1
                && order.count == 0
                && order.extra == 2
                && order.row.inletOnly()
                && order.row.limit() == 0
                && order.row.stored == 3
                && order.second.from == wireSlot,
            "no plate source required");
        inletPacket(offer);
        BufferRoute stale = route();
        Selection old = stale.preview().preset;
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(2, plates));
        require(!stale.confirm(old) && count(out, wires) == 2, "covered surplus changed");
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(1, plates));
        require(route().preview().preset == null, "uncovered plate");
        inlet.setInventorySlotContents(2, GTUtility.copyAmount(2, plates));
        require(route().preview().preset == null, "third slot cannot cover the pair");
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(3, plates));
        require(route().preview().preset == null, "duplicate plate stack");
        inlet.setInventorySlotContents(2, null);
        stale = route();
        old = stale.preview().preset;
        owner.capabilities.allowEdit = false;
        require(old != null && !stale.confirm(old), "denied inlet credit");
        owner.capabilities.allowEdit = true;
        stale = route();
        old = stale.preview().preset;
        inlet.getStackInSlot(1)
            .setStackDisplayName("changed");
        require(!stale.confirm(old) && route().preview().preset == null, "tagged inlet substitution");
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(3, plates));
        stale = route();
        old = stale.preview().preset;
        for (int i = 1; i < 27; i++) end.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
        require(!stale.confirm(old) && route().preview().preset == null, "no second output");
        for (int i = 1; i < 27; i++) end.setInventorySlotContents(i, null);
        ItemStack untouched = inlet.getStackInSlot(1);
        require(
            count(out, null) == 2 && count(inlet, null) == 4
                && pending.confirm(order)
                && !pending.confirm(order)
                && count(out, null) == 0
                && inlet.getStackInSlot(1) == untouched
                && count(inlet, plates) == 3
                && count(inlet, wires) == 3,
            "wire debit once, original plate stack untouched");
        checkSuppliedLoad(1);

        // Reverse the missing source. A full inlet slot has no normal top-up row.
        out.setInventorySlotContents(plateSlot, GTUtility.copyAmount(2, plates));
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(64, wires));
        inlet.setInventorySlotContents(1, null);
        pending = route();
        offer = pending.preview();
        order = offer.preset;
        require(
            offer.usesInletStock() && order.count == 2
                && order.extra == 0
                && order.second.inletOnly()
                && order.second.stored == 64
                && order.row.to == 1,
            "full wire stack covers the other lane");
        inletPacket(offer);
        require(
            pending.confirm(order) && count(out, null) == 0 && count(inlet, wires) == 64 && count(inlet, plates) == 2,
            "only plates moved");
        checkSuppliedLoad(61);
        System.out.println(
            "GTIE PASS: M1t exact 1+3 after paired supply, 0/1/61 spare, stale and revoked approvals rejected");
        for (MTEBasicMachine machine : next) require(
            machine.getStackInSlot(machine.getInputSlot()) == null && machine.getBaseMetaTileEntity()
                .getStoredEU() == 0,
            "loading waits for separate approval");
        out.setInventorySlotContents(plateSlot, GTUtility.copyAmount(1, plates));
        out.setInventorySlotContents(wireSlot, GTUtility.copyAmount(2, wires));
        inlet.setInventorySlotContents(0, GTUtility.copyAmount(3, wires));
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(3, plates));
        System.out.println(
            "GTIE PASS: M1s inlet stock 0+2 and 2+0, stale, access, replay, malformed and outlet conflict rejected");
    }

    private FabricationPair receiving(FabricationPair.Transfer transfer) {
        FabricationPair pair = pair((TileEntity) inlet);
        pair.transfer = transfer;
        return pair;
    }

    private void checkSuppliedLoad(int surplus) {
        FabricationPair.Transfer receipt = FabricationUI.INSTANCE.takeTransfer(owner);
        require(receipt != null && FabricationUI.INSTANCE.takeTransfer(owner) == null, "one paired receipt");
        FabricationPair section = receiving(receipt);
        FabricationPlan page = section.openingPreview();
        FabricationPreset saved = section.preset(page);
        require(saved.fromTransfer() && saved.bend == 1 && saved.wire == 3, "repeat exact paired cycles");
        FabricationPlan load = saved.route(page)
            .select(saved.bend, saved.wire);
        require(load.inputs() == 5 && count(inlet, null) == 5 + surplus, "leave excess stock");
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            saved.write(packet);
            page.write(packet);
            FabricationPreset hint = FabricationPreset.read(packet);
            FabricationPlan copy = FabricationPlan.read(packet, owner.dimension);
            require(hint.fromTransfer() && hint.validFor(copy) && hint.matches(copy, load), "exact load review");
            packet.clear();
            packet.writeLong(74)
                .writeByte(1)
                .writeByte(3);
            int route = saved.route(page) == page ? 1 : 2;
            FabricationUI.Command request = FabricationUI.Command.read(page, route, 74, packet);
            require(request != null && !request.saveOnly && request.order.same(load), "separate paired approval");
            packet.readerIndex(0);
            packet.writeByte(1);
            require(FabricationUI.Command.read(page, route, 74, packet) == null, "no client receipt bit");
        } finally {
            packet.release();
        }
        require(
            !section.preset(section.openingPreview())
                .fromTransfer(),
            "closing consumes the receipt");
        if (surplus != 61) return;
        section = receiving(receipt);
        require(
            section.preset(section.openingPreview())
                .fromTransfer(),
            "full stack can supply three cycles");
        ItemStack wires = inlet.getStackInSlot(0);
        wires.stackSize--;
        FabricationPair fresh = receiving(receipt);
        require(
            !fresh.preset(fresh.openingPreview())
                .fromTransfer() && !section.confirm(load),
            "changed wire stock");
        wires.stackSize++;
        require(!section.confirm(load), "no retry after stale approval");
        section = receiving(receipt);
        section.openingPreview();
        NBTTagCompound personal = owner.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        NBTTagCompound original = personal.getCompoundTag(FabricationPreset.KEY);
        personal.removeTag(FabricationPreset.KEY);
        require(!section.confirm(load), "preset withdrawn before load");
        personal.setTag(FabricationPreset.KEY, original);
        section = receiving(receipt);
        section.openingPreview();
        owner.capabilities.allowEdit = false;
        require(!section.confirm(load), "access revoked before load");
        owner.capabilities.allowEdit = true;
        require(count(inlet, null) == 66 && inlet.getStackInSlot(0) == wires, "denied loads leave stock in place");
    }

    private void inletPacket(BufferOffer page) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(packet);
            int size = packet.writerIndex();
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            require(
                copy != null && copy.usesInletStock()
                    && copy.accepts(copy.preset)
                    && copy.preset.row.same(page.preset.row)
                    && copy.preset.second.same(page.preset.second)
                    && copy.preset.count == page.preset.count
                    && copy.preset.extra == page.preset.extra
                    && copy.singleStack == page.singleStack
                    && copy.rows.size() == 1,
                "inlet review round trip");
            packet.setIndex(0, size - 1);
            require(BufferOffer.read(packet, owner.dimension) == null, "truncated inlet quote");
            packet.setIndex(0, size);
            packet.setByte(12, 1);
            require(BufferOffer.read(packet, owner.dimension) == null, "empty inlet cannot offer credit");
            packet.setByte(12, 0);
            packet.setByte(size - 1, 0);
            packet.readerIndex(0);
            require(BufferOffer.read(packet, owner.dimension) == null, "zero inlet cycles");
            packet.clear();
            packet.writeLong(24)
                .writeByte(1)
                .writeByte(1);
            require(page.request(1, 24, packet) == null, "inlet is not a source row");
            packet.clear();
            packet.writeLong(24);
            require(page.request(9, 23, packet) == null, "stale inlet approval");
            packet.readerIndex(0);
            require(page.request(9, 24, packet) == page.preset, "inlet approval by revision");
        } finally {
            packet.release();
        }
    }

    private void checkPair() {
        BufferRoute stale = route();
        Selection choice = both(stale);
        BufferOffer limits = new BufferOffer(stale.preview().target, true);
        BufferOffer.Row plates = new BufferOffer.Row(0, 0, GTUtility.copyAmount(64, choice.row.stack), 0);
        BufferOffer.Row wire = new BufferOffer.Row(1, 0, GTUtility.copyAmount(64, choice.second.stack), 0);
        BufferOffer.Row repeated = new BufferOffer.Row(2, 0, wire.stack, 0);
        limits.rows.add(plates);
        limits.rows.add(wire);
        limits.rows.add(repeated);
        require(
            limits.accepts(new Selection(plates, 32, wire, 32)) && !limits.accepts(new Selection(plates, 32, wire, 33))
                && !limits.accepts(new Selection(wire, 1, repeated, 1))
                && !limits.accepts(new Selection(plates, 1, wire, 0)),
            "combined limit and distinct materials");
        int slot = choice.second.from;
        out.setInventorySlotContents(slot, GTUtility.copyAmount(5, choice.second.stack));
        require(!stale.confirm(choice) && count(inlet, null) == 0 && count(out, null) == 7, "second source changed");
        out.setInventorySlotContents(slot, choice.second.stack.copy());

        BufferRoute denied = route();
        choice = both(denied);
        end.setOwnerUuid(UUID.randomUUID());
        require(!denied.confirm(choice) && count(inlet, null) == 0 && count(out, null) == 8, "both denied");
        end.setOwnerUuid(owner.getUniqueID());

        BufferRoute blocked = route();
        choice = both(blocked);
        inlet.setInventorySlotContents(1, GTUtility.copyAmount(64, choice.second.stack));
        require(!blocked.confirm(choice) && count(inlet, null) == 64 && count(out, null) == 8, "second slot taken");
        inlet.setInventorySlotContents(1, FabricationSmoke.input(0));
        BufferRoute noRoom = route();
        require(!noRoom.confirm(both(noRoom)) && count(inlet, null) == 2 && count(out, null) == 8, "one free position");
        inlet.setInventorySlotContents(1, null);

        BufferRoute transfer = route();
        BufferOffer offer = transfer.preview();
        choice = both(transfer);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            offer.write(packet);
            BufferOffer copy = BufferOffer.read(packet, owner.dimension);
            require(
                copy != null && copy.emptyInlet && copy.secondSlot(copy.rows.get(0), copy.rows.get(1)) == 1,
                "empty destination");
            packet.clear();
            int steel = offer.rows.indexOf(choice.row);
            packet.writeLong(42)
                .writeByte(steel)
                .writeByte(2)
                .writeByte(steel)
                .writeByte(2);
            require(offer.request(2, 42, packet) == null, "duplicate source");
            packet.setIndex(0, 10);
            require(offer.request(2, 42, packet) == null, "truncated pair");
            packet.setIndex(0, 12);
            packet.setByte(10, 1 - steel);
            require(offer.request(1, 42, packet) == null, "extra row");
            choice = offer.request(2, 42, packet);
            require(
                choice != null && choice.total() == 4 && transfer.confirm(choice) && !transfer.confirm(choice),
                "one paired approval");
        } finally {
            packet.release();
        }
        require(
            count(out, null) == 4 && count(out, FabricationSmoke.input(1)) == 4
                && count(inlet, null) == 4
                && ItemStack.areItemStacksEqual(inlet.getStackInSlot(0), FabricationSmoke.output(0))
                && ItemStack.areItemStacksEqual(inlet.getStackInSlot(1), FabricationSmoke.input(1)),
            "both delivered");
        for (MTEBasicMachine machine : next)
            require(machine.getStackInSlot(machine.getInputSlot()) == null, "wait for processing approval");
        FabricationPair finish = pair((TileEntity) inlet);
        FabricationPlan plan = finish.preview();
        require(
            plan != null && plan.lanes[0].forecast.isItemEqual(doublePlate())
                && plan.lanes[0].cycles == 1
                && plan.lanes[1].cycles == 2
                && finish.confirm(plan),
            "double plate and fine wire approval");
        plateCost = plan.lanes[0].ticks * plan.lanes[0].rate;
        for (MTEBasicMachine machine : next)
            require(((BaseMetaTileEntity) machine.getBaseMetaTileEntity()).setStoredEU(CHARGE), "power both");
    }

    private static ItemStack doublePlate() {
        return GTOreDictUnificator.get(OrePrefixes.plateDouble, Materials.Steel, 1);
    }

    void verify() {
        if (paired) {
            require(
                sent && count(out, null) == 4
                    && count(out, FabricationSmoke.input(1)) == 4
                    && count(inlet, null) == 0
                    && count(end, null) == 0
                    && count(collector, null) == 9
                    && count(collector, doublePlate()) == 1
                    && count(collector, FabricationSmoke.output(1)) == 8,
                "joint production");
            require(
                plateCost > 0 && CHARGE - next[0].getBaseMetaTileEntity()
                    .getStoredEU() == plateCost
                    && CHARGE - next[1].getBaseMetaTileEntity()
                        .getStoredEU() == 12800,
                "both GT costs");
            System.out.println(
                "GTIE PASS: M1g 2 plates and 2 wires to 1 double and 8 fine, 4 wires retained, EU " + plateCost
                    + "+12800, stale, denial, capacity, replay");
            return;
        }
        require(
            sent && count(inlet, null) == 0
                && count(out, FabricationSmoke.input(1)) == 4
                && count(out, FabricationSmoke.output(0)) == 2
                && count(out, null) == 6
                && count(end, null) == 0
                && count(collector, null) == 8
                && count(collector, FabricationSmoke.output(1)) == 8,
            "no extra transfers");
        require(
            CHARGE - first[0].getBaseMetaTileEntity()
                .getStoredEU() == 10752 && CHARGE
                    - first[1].getBaseMetaTileEntity()
                        .getStoredEU()
                    == wireCost
                && CHARGE - next[1].getBaseMetaTileEntity()
                    .getStoredEU() == 12800,
            "unchanged GT costs");
        System.out.println(
            "GTIE PASS: M1f 3 ingots to 6 wires, moved 2 to 8 fine wires, retained 4 and 2 plates, EU 10752+" + wireCost
                + "+12800, stale, full, revoked and replay");
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError("GTIE M1f " + why);
    }
}
