package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;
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

    BathSmoke(WorldServer world, int x, int y, int z) {
        x = (x & ~15) + 7;
        z = (z & ~15) + 7;
        pos = new Pos(world.provider.dimensionId, x, y, z);
        player = new ToolSmoke.Tester(world, "F1");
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
            buf.clear();
            quote.write(buf);
            buf.writeByte(1);
            require(BathQuote.read(buf, player.dimension) == null, "trailing bytes");
            require(!BathUI.INSTANCE.canInteractWith(player, BathUI.INSTANCE.readGuiData(player, buf)), "forged open");
            BathUI.Sync sync = new BathUI.Sync(display);
            require(!sync.request(1) && !sync.request(3), "partial must be explicit");
            buf.clear();
            buf.writeLong(72);
            sync.readOnServer(2, buf);
            require(!sync.partial(), "stale revision");
            buf.clear();
            buf.writeLong(71)
                .writeByte(1);
            sync.readOnServer(2, buf);
            require(!sync.partial(), "bad size");
            require(
                sync.request(2) && sync.partial() && !sync.request(2) && sync.request(3) && !sync.request(3),
                "one confirmation");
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

    boolean tick() {
        if (++ticks == 30) exercise();
        if (started == 0 || bath.mMaxProgresstime != 0 || bath.getStackInSlot(bath.getInputSlot()) != null)
            return false;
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
            require(
                machine.setStoredEU(8192)
                    && source.fill(ForgeDirection.WEST, Materials.Water.getFluid(1250), true) == 1250,
                "second lot");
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
        System.out.println(
            "GTIE PASS: F1 10/16 waited, full and partial yielded 16+10 hydrated coal, 6 left, 3250 mB, " + firstCost
                + "+"
                + paid
                + " EU");
        return true;
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError("GTIE F1 " + why);
    }
}
