package com.gtie.forge;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.common.tileentities.storage.MTESuperTank;
import io.netty.buffer.Unpooled;

/** Run actual GT processing after admission. Only the fixture supplies materials and charge. */
final class BathSmoke {

    private final ToolSmoke.Tester player;
    private final Pos pos;
    private final BaseMetaTileEntity source, machine;
    private final MTESuperTank tank;
    private final MTEBasicMachine bath;
    private final TileEntityChest chest;
    private int ticks, started, completed;
    private long firstCost;
    private final boolean primed;

    BathSmoke(WorldServer world, int x, int y, int z, boolean primed) {
        this.primed = primed;
        x = (x & ~15) + (primed ? 11 : 7);
        z = (z & ~15) + 7;
        pos = new Pos(world.provider.dimensionId, x, y, z);
        player = new ToolSmoke.Tester(world, primed ? "F1b" : "F1");
        player.setPosition(x + .5, y + 1, z + 1.5);
        place(world, player, x, y, z);
        source = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        machine = (BaseMetaTileEntity) world.getTileEntity(x, y + 1, z);
        tank = (MTESuperTank) source.getMetaTileEntity();
        bath = (MTEBasicMachine) machine.getMetaTileEntity();
        chest = (TileEntityChest) world.getTileEntity(x, y + 2, z);
    }

    static void place(WorldServer world, EntityPlayerMP actor, int x, int y, int z) {
        for (int i = 0; i < 2; i++) {
            ItemStack stack = (i == 0 ? ItemList.Super_Tank_LV : ItemList.Machine_MV_ChemicalBath).get(1);
            require(
                world.isAirBlock(x, y + i, z) && ((ItemBlock) stack.getItem())
                    .placeBlockAt(stack, actor, world, x, y + i, z, 1, .5F, .5F, .5F, 0),
                "setup");
            BaseMetaTileEntity host = (BaseMetaTileEntity) world.getTileEntity(x, y + i, z);
            if (i == 1)
                require(((MTEBasicMachine) host.getMetaTileEntity()).setMainFacing(ForgeDirection.SOUTH), "face");
            host.setFrontFacing(ForgeDirection.NORTH);
        }
        require(world.isAirBlock(x, y + 2, z) && world.setBlock(x, y + 2, z, Blocks.chest), "chest");
        ((TileEntityChest) world.getTileEntity(x, y + 2, z)).setInventorySlotContents(0, coal(16));
    }

    static ItemStack coal(int count) {
        return GTOreDictUnificator.get(OrePrefixes.dust, Materials.Coal, count);
    }

    static ItemStack product(int count) {
        return GTOreDictUnificator.get(OrePrefixes.dust, Materials.HydratedCoal, count);
    }

    private BathBatch batch() {
        BathBatch batch = BathBatch.bind(player, pos, source);
        require(batch != null && batch.valid(player), "access");
        return batch;
    }

    private void balance(int inChest, int stored, int loaded) {
        require(
            ItemStack.areItemStacksEqual(chest.getStackInSlot(0), inChest == 0 ? null : coal(inChest)),
            "chest " + inChest);
        require(water(tank.getDrainableStack(), stored), "source " + stored);
        require(water(bath.getFillableStack(), 125 * loaded), "bath " + loaded);
        require(
            ItemStack.areItemStacksEqual(bath.getStackInSlot(bath.getInputSlot()), loaded == 0 ? null : coal(loaded)),
            "items " + loaded);
    }

    private static boolean water(FluidStack fluid, int amount) {
        return amount == 0 ? fluid == null
            : Materials.Water.getFluid(amount)
                .isFluidStackIdentical(fluid);
    }

    private void controls(BathBatch offer, BathQuote quote) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            BathUI.Display display = new BathUI.Display(player, offer, quote, 71);
            BathUI.INSTANCE.writeGuiData(display, buf);
            require(buf.readLong() == 71 && quote.same(BathQuote.read(buf, player.dimension)), "round trip");
            for (int invalid : new int[] { 0, 65, 255 }) {
                buf.clear();
                quote.write(buf);
                buf.setByte(buf.writerIndex() - 5, invalid);
                require(BathQuote.read(buf, player.dimension) == null, "invalid output capacity");
            }
            buf.clear();
            quote.write(buf);
            buf.setByte(buf.writerIndex() - 6, quote.capacity + 1);
            require(BathQuote.read(buf, player.dimension) == null, "excess output count");
            for (int invalid : new int[] { -1, 32001 }) {
                buf.clear();
                quote.write(buf);
                buf.setInt(buf.writerIndex() - 4, invalid);
                require(BathQuote.read(buf, player.dimension) == null, "invalid bath quantity");
            }
            buf.clear();
            quote.write(buf);
            buf.writerIndex(buf.writerIndex() - 1);
            require(BathQuote.read(buf, player.dimension) == null, "truncated bath quantity");
            buf.clear();
            quote.write(buf);
            buf.writeByte(1);
            require(BathQuote.read(buf, player.dimension) == null, "trailing bytes");
            require(!BathUI.INSTANCE.canInteractWith(player, BathUI.INSTANCE.readGuiData(player, buf)), "forged open");
            BathUI.Sync sync = new BathUI.Sync(display);
            require(!sync.request(1, quote.requested) && !sync.request(3, quote.requested), "partial must be explicit");
            buf.clear();
            buf.writeLong(72)
                .writeByte(quote.requested);
            sync.readOnServer(2, buf);
            require(!sync.partial(), "stale revision");
            buf.clear();
            buf.writeLong(71);
            sync.readOnServer(2, buf);
            require(!sync.partial(), "missing quantity");
            buf.clear();
            buf.writeLong(71)
                .writeByte(quote.requested)
                .writeByte(1);
            sync.readOnServer(2, buf);
            require(!sync.partial(), "trailing bytes");
            for (int invalid : new int[] { 0, quote.input.stackSize + 1, 255 }) {
                buf.clear();
                buf.writeLong(71)
                    .writeByte(invalid);
                sync.readOnServer(2, buf);
                require(!sync.partial(), "invalid quantity");
            }
            int count = quote.requested;
            buf.clear();
            buf.writeLong(71)
                .writeByte(count);
            sync.readOnServer(2, buf);
            require(
                sync.partial() && !sync.request(2, count)
                    && !sync.request(1, 1)
                    && !sync.request(3, count - 1)
                    && sync.request(3, count)
                    && !sync.request(3, count),
                "one confirmation for the armed quantity");
        } finally {
            buf.release();
        }
    }

    private void exercise() {
        require(source.fill(ForgeDirection.WEST, Materials.Water.getFluid(1250), true) == 1250, "fill");
        BathBatch offer = batch();
        BathQuote quote = offer.preview();
        require(quote != null && quote.required() == 2000 && quote.available() == 10 && quote.canSplit(), "10/16");
        controls(offer, quote);
        require(offer.confirm(quote, false) == 0 && offer.confirm(quote, true) == 0, "no unconfirmed partial");
        balance(16, 1250, 0);
        BathBatch denied = batch();
        player.capabilities.allowEdit = false;
        require(denied.confirm(quote, true) == 0, "revoked");
        player.capabilities.allowEdit = true;
        ToolSmoke.Tester stranger = new ToolSmoke.Tester((WorldServer) player.worldObj, "Other");
        stranger.setPosition(player.posX, player.posY, player.posZ);
        require(
            BathBatch.bind(stranger, pos, source)
                .preview() == null,
            "owner");
        BathBatch changed = batch();
        chest.setInventorySlotContents(0, coal(15));
        require(changed.confirm(quote, true) == 0, "changed item lot");
        chest.setInventorySlotContents(0, coal(16));
        BathBatch blocked = batch();
        machine.setInventorySlotContents(bath.getOutputSlot(), product(64));
        require(blocked.confirm(quote, true) == 0, "occupied output");
        machine.setInventorySlotContents(bath.getOutputSlot(), null);
        BathBatch stale = batch();
        require(source.fill(ForgeDirection.WEST, Materials.Water.getFluid(750), true) == 750, "top-up");
        require(stale.confirm(quote, true) == 0, "stale fluid lot");
        balance(16, 2000, 0);
        BathBatch ready = batch();
        BathQuote full = ready.preview();
        require(
            full != null && !full.canSplit() && ready.confirm(full, false) == 16 && ready.confirm(full, false) == 0,
            "full once");
        balance(0, 0, 16);
        require(machine.getStoredEU() == 0 && machine.setStoredEU(8192), "no free power");
        started = 16;
    }

    private void prime() {
        require(
            machine.fill(ForgeDirection.DOWN, Materials.Water.getFluid(500), true) == 500
                && source.fill(ForgeDirection.WEST, Materials.Water.getFluid(750), true) == 750,
            "split fill");
    }

    private void exercisePrimed() {
        prime();
        BathBatch offer = batch();
        BathQuote q = offer.preview();
        require(
            q != null && q.inBath == 500
                && q.stock.amount == 750
                && q.available() == 10
                && q.shortage() == 750
                && q.draw(10) == 750,
            "split 10/16");
        controls(offer, q);
        require(offer.confirm(q, false) == 0 && offer.confirm(q, true) == 0, "wait and replay");
        BathBatch denied = batch();
        machine.setOwnerUuid(UUID.randomUUID());
        require(denied.confirm(q, true) == 0, "lost bath ownership");
        machine.setOwnerUuid(player.getUniqueID());
        BathBatch shifted = batch();
        bath.setFillableStack(Materials.Water.getFluid(625));
        tank.setDrainableStack(Materials.Water.getFluid(625));
        require(
            shifted.confirm(q, true) == 0 && water(bath.getFillableStack(), 625)
                && water(tank.getDrainableStack(), 625),
            "stale equal total");
        tank.setDrainableStack(Materials.Water.getFluid(750));
        bath.setFillableStack(new FluidStack(FluidRegistry.LAVA, 500));
        require(batch().preview() == null, "incompatible bath");
        FluidStack tagged = Materials.Water.getFluid(500);
        tagged.tag = new NBTTagCompound();
        bath.setFillableStack(tagged);
        require(batch().preview() == null, "tagged bath");
        bath.setFillableStack(Materials.Water.getFluid(500));
        BathBatch stale = batch();
        require(source.fill(ForgeDirection.WEST, Materials.Water.getFluid(750), true) == 750, "split top-up");
        require(
            stale.confirm(q, true) == 0 && water(tank.getDrainableStack(), 1500)
                && water(bath.getFillableStack(), 500)
                && chest.getStackInSlot(0).stackSize == 16
                && bath.getStackInSlot(bath.getInputSlot()) == null,
            "changed split and no debit");
        BathBatch ready = batch();
        BathQuote full = ready.preview();
        require(
            full != null && full.shortage() == 0
                && full.draw(16) == 1500
                && ready.confirm(full, false) == 16
                && ready.confirm(full, false) == 0,
            "split full once");
        balance(0, 0, 16);
        require(machine.getStoredEU() == 0 && machine.setStoredEU(8192), "test power");
        started = 16;
    }

    private void withoutDraw() {
        machine.setInventorySlotContents(bath.getOutputSlot(), null);
        require(
            machine.setStoredEU(0) && machine.fill(ForgeDirection.DOWN, Materials.Water.getFluid(875), true) == 875,
            "bath-only surplus");
        BathBatch offer = batch();
        BathQuote q = offer.preview();
        require(
            q != null && q.available() == 6
                && q.draw(6) == 0
                && offer.confirm(q, false) == 6
                && offer.confirm(q, false) == 0,
            "bath-only load");
        require(
            water(bath.getFillableStack(), 875) && tank.getDrainableStack() == null
                && chest.getStackInSlot(0) == null
                && ItemStack.areItemStacksEqual(bath.getStackInSlot(bath.getInputSlot()), coal(6)),
            "no zero drain");
    }

    private void repeat() {
        int slot = bath.getOutputSlot();
        require(machine.setStoredEU(0), "stop before repeat");
        chest.setInventorySlotContents(0, coal(16));
        require(source.fill(ForgeDirection.WEST, Materials.Water.getFluid(2000), true) == 2000, "repeat water");

        machine.setInventorySlotContents(slot, coal(48));
        require(batch().preview() == null, "different product");
        ItemStack tagged = product(48);
        tagged.setTagCompound(new NBTTagCompound());
        machine.setInventorySlotContents(slot, tagged);
        require(batch().preview() == null, "tagged product");
        machine.setInventorySlotContents(slot, product(64));
        BathQuote filled = batch().preview();
        require(
            filled != null && filled.available() == 0
                && !filled.canSplit()
                && filled.dispatch(false) == 0
                && filled.dispatch(true) == 0,
            "no output space");

        machine.setInventorySlotContents(slot, product(49));
        BathBatch blocked = batch();
        BathQuote limited = blocked.preview();
        require(
            limited != null && limited.available() == 15
                && limited.toRemove() == 1
                && limited.shortage() == 0
                && blocked.confirm(limited, false) == 0,
            "no implicit smaller repeat");
        controls(batch(), limited);
        balance(16, 2000, 0);
        require(ItemStack.areItemStacksEqual(product(49), bath.getStackInSlot(slot)), "no debit at 49");

        BathBatch stale = batch();
        chest.setInventorySlotContents(1, machine.decrStackSize(slot, 1));
        require(stale.confirm(limited, true) == 0, "more room needs review");
        BathBatch denied = batch();
        BathQuote full = denied.preview();
        require(full != null && full.produced == 48 && full.dispatch(false) == 16, "48 plus 16");
        player.capabilities.allowEdit = false;
        require(denied.confirm(full, false) == 0, "revoked before repeat");
        player.capabilities.allowEdit = true;
        BathBatch changed = batch();
        machine.setInventorySlotContents(slot, product(47));
        require(changed.confirm(full, false) == 0, "changed but still fits");
        machine.setInventorySlotContents(slot, product(48));
        balance(16, 2000, 0);
        BathBatch fresh = batch();
        require(fresh.confirm(full, false) == 16 && fresh.confirm(full, false) == 0, "repeat once");
        balance(0, 0, 16);
        require(
            ItemStack.areItemStacksEqual(product(48), bath.getStackInSlot(slot)) && machine.setStoredEU(8192),
            "existing product intact");
        started = 16;
    }

    private boolean repeatDone() {
        int slot = bath.getOutputSlot();
        require(ItemStack.areItemStacksEqual(product(64), bath.getStackInSlot(slot)), "merged output");
        for (int i = 1; i < bath.mOutputItems.length; i++) require(bath.getStackInSlot(slot + i) == null, "no spill");
        long paid = 8192 - machine.getStoredEU();
        require(paid * 16 == firstCost * started, "normal repeat cost");
        if (started == 16) {
            balance(0, 0, 0);
            chest.setInventorySlotContents(2, machine.decrStackSize(slot, 15));
            chest.setInventorySlotContents(0, coal(16));
            require(
                source.fill(ForgeDirection.WEST, Materials.Water.getFluid(2000), true) == 2000
                    && machine.setStoredEU(8192),
                "partial repeat setup");
            BathBatch next = batch();
            BathQuote quote = next.preview();
            require(
                quote != null && next.confirm(quote, true) == 15 && next.confirm(quote, true) == 0,
                "explicit output-limited repeat once");
            balance(1, 125, 15);
            started = 15;
            return false;
        }
        balance(1, 125, 0);
        require(
            ItemStack.areItemStacksEqual(product(1), chest.getStackInSlot(1))
                && ItemStack.areItemStacksEqual(product(15), chest.getStackInSlot(2)),
            "all withdrawals accounted for");
        System.out.println(
            "GTIE PASS: F1c 48+16 and 49+15, 64 in slot one, 16 withdrawn, 1 dust and 125 mB left, " + firstCost
                + "+"
                + paid
                + " EU");
        bulk();
        capacityLimit();
        return true;
    }

    private void bulk() {
        require(machine.setStoredEU(0), "stop before bulk");
        chest.setInventorySlotContents(3, machine.decrStackSize(bath.getOutputSlot(), 64));
        chest.setInventorySlotContents(0, coal(64));
        require(source.fill(ForgeDirection.WEST, Materials.Water.getFluid(1125), true) == 1125, "bulk water");
        BathBatch offer = batch();
        BathQuote all = offer.preview();
        require(all != null && all.requested == 64 && all.select(0) == null && all.select(65) == null, "whole supply");
        controls(offer, all);
        BathQuote lot = all.select(16);
        require(
            lot != null && lot.required() == 2000
                && lot.shortage() == 750
                && lot.dispatch(true) == 10
                && lot.select(64)
                    .same(all)
                && !lot.same(all)
                && all.required() == 8000
                && offer.confirm(lot, false) == 0,
            "wait for 16 of 64");
        BathUI.Sync smaller = new BathUI.Sync(new BathUI.Display(player, batch(), all, 19));
        require(
            smaller.request(2, 16) && !smaller.request(3, 64) && smaller.request(3, 16),
            "same ten available, different request");
        balance(64, 1250, 0);
        BathBatch stale = batch();
        require(
            source.fill(ForgeDirection.WEST, Materials.Water.getFluid(750), true) == 750
                && stale.confirm(lot, true) == 0,
            "invalidated exception");
        BathBatch changed = batch();
        BathQuote selected = changed.preview()
            .select(16);
        chest.setInventorySlotContents(0, coal(63));
        require(changed.confirm(selected, false) == 0, "source still sufficient but changed");
        balance(63, 2000, 0);
        chest.setInventorySlotContents(0, coal(64));
        BathBatch denied = batch();
        machine.setOwnerUuid(UUID.randomUUID());
        require(denied.confirm(selected, false) == 0, "bulk ownership revoked");
        machine.setOwnerUuid(player.getUniqueID());
        balance(64, 2000, 0);
        BathBatch fresh = batch();
        require(fresh.confirm(selected, false) == 16 && fresh.confirm(selected, false) == 0, "one selection");
        balance(48, 0, 16);
        require(ItemStack.areItemStacksEqual(chest.getStackInSlot(3), product(64)), "previous products retained");
        System.out.println("GTIE PASS: F1d 16 of 64, 10 waiting, changed quantity, rights, water and replay");
    }

    private void capacityLimit() {
        // Keep the earlier test loads separate and switch the idle, unpowered rig to the real GT resin recipe.
        chest.setInventorySlotContents(4, chest.decrStackSize(0, 64));
        chest.setInventorySlotContents(5, machine.decrStackSize(bath.getInputSlot(), 64));
        bath.setFillableStack(null);
        chest.setInventorySlotContents(0, ItemList.WovenKevlar.get(64));
        FluidStack resin = Materials.PolyurethaneResin.getFluid(64000);
        require(source.fill(ForgeDirection.WEST, resin.copy(), true) == 64000, "supply resin");
        BathBatch offer = batch();
        BathQuote all = offer.preview();
        require(
            all != null && all.oversized()
                && all.requested == 64
                && all.required() == 64000
                && all.perItem == 1000
                && ItemStack.areItemStacksEqual(all.output, Materials.Kevlar.getPlates(1)),
            "review full supply");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            all.write(buf);
            require(all.same(BathQuote.read(buf, player.dimension)), "oversize review round trip");
            buf.setInt(16, 32001);
            buf.readerIndex(0);
            require(BathQuote.read(buf, player.dimension) == null, "single item over capacity");
        } finally {
            buf.release();
        }
        BathUI.Sync sync = new BathUI.Sync(new BathUI.Display(player, offer, all, 21));
        for (int n = 33; n <= 64; n++) {
            require(!sync.request(1, n) && !sync.request(2, n) && !sync.request(3, n), "oversize approval");
        }
        require(offer.confirm(all, false) == 0 && batch().confirm(all.select(33), true) == 0, "no clamping");
        BathQuote half = all.select(32);
        require(
            !half.oversized() && half.dispatch(false) == 32
                && half.draw(32) == 32000
                && half.select(64)
                    .oversized()
                && !half.canSplit(),
            "exact fit");
        require(
            resin.isFluidStackIdentical(tank.getDrainableStack()) && bath.getFillableStack() == null
                && ItemStack.areItemStacksEqual(chest.getStackInSlot(0), ItemList.WovenKevlar.get(64)),
            "no debit");
        BathBatch stale = batch();
        tank.setDrainableStack(Materials.PolyurethaneResin.getFluid(63999));
        require(stale.confirm(half, false) == 0, "changed resin");
        tank.setDrainableStack(resin.copy());
        BathBatch fresh = batch();
        require(fresh.confirm(half, false) == 32 && fresh.confirm(half, false) == 0, "admit once");
        FluidStack remaining = Materials.PolyurethaneResin.getFluid(32000);
        require(
            remaining.isFluidStackIdentical(tank.getDrainableStack())
                && remaining.isFluidStackIdentical(bath.getFillableStack())
                && ItemStack.areItemStacksEqual(chest.getStackInSlot(0), ItemList.WovenKevlar.get(32))
                && ItemStack.areItemStacksEqual(bath.getStackInSlot(bath.getInputSlot()), ItemList.WovenKevlar.get(32)),
            "resin balance");
        System.out
            .println("GTIE PASS: F1e 32 of 64 woven Kevlar, 32000 mB held, 32000 left, oversize, stale and replay");
    }

    boolean tick() {
        if (++ticks == 30) {
            if (primed) exercisePrimed();
            else exercise();
        }
        if (started == 0 || bath.mMaxProgresstime != 0 || bath.getStackInSlot(bath.getInputSlot()) != null)
            return false;
        if (completed == 26) return repeatDone();
        require(
            ItemStack.areItemStacksEqual(product(started), bath.getStackInSlot(bath.getOutputSlot())),
            "real output " + started);
        balance(started == 16 ? 0 : 6, 0, 0);
        long paid = 8192 - machine.getStoredEU();
        require(paid > 0, "EU");
        completed += started;
        if (completed == 16) {
            firstCost = paid;
            machine.setInventorySlotContents(bath.getOutputSlot(), null);
            chest.setInventorySlotContents(0, coal(16));
            require(machine.setStoredEU(8192), "second charge");
            if (primed) prime();
            else require(source.fill(ForgeDirection.WEST, Materials.Water.getFluid(1250), true) == 1250, "second lot");
            BathBatch next = batch();
            BathQuote quote = next.preview();
            require(
                quote != null && next.confirm(quote, true) == 10 && next.confirm(quote, true) == 0,
                "explicit partial once");
            balance(6, 0, 10);
            started = 10;
            return false;
        }
        require(completed == 26 && paid * 16 == firstCost * 10, "same EU per output");
        if (primed) withoutDraw();
        System.out.println(
            (primed ? "GTIE PASS: F1b 500 in bath, 1500+750 drawn, 16+10 hydrated coal, bath-only surplus, "
                : "GTIE PASS: F1 10/16 waited, full and partial yielded 16+10 hydrated coal, 6 left, 3250 mB, ")
                + firstCost
                + "+"
                + paid
                + " EU");
        if (primed) return true;
        repeat();
        return false;
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError("GTIE F1 " + why);
    }
}
