package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.world.ChunkPosition;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PatternPage.Row;

import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.RecipeMaps;

/** F01/F02 native reference only. A rolled output by itself is not evidence of a deterministic yield. */
final class ProcessProfile {

    enum Status {
        READY,
        RESCAN,
        HOST,
        START,
        FEED,
        RECIPE
    }

    final Status status;
    final boolean wire;
    final int voltage, selector, ticks, eut;
    final ItemStack input, output;
    final MachineRunway now;

    private ProcessProfile(Status status, boolean wire, int voltage, int selector, int ticks, int eut, ItemStack input,
        ItemStack output, MachineRunway now) {
        this.now = now;
        this.status = status;
        this.wire = wire;
        this.voltage = voltage;
        this.selector = selector;
        this.ticks = ticks;
        this.eut = eut;
        this.input = input;
        this.output = output;
    }

    private static ProcessProfile unavailable(Status status) {
        return new ProcessProfile(status, false, 0, 0, 0, 0, null, null, null);
    }

    static ProcessProfile inspect(EntityPlayer player, SurveyUI.Display display, int x, int y, int z) {
        Survey page = display.page;
        if (display.source == null || !SurveyUI.INSTANCE.canInteractWith(player, display)
            || x < 0
            || x >= page.width
            || y < 0
            || y >= page.height
            || z < 0
            || z >= page.depth) return unavailable(Status.RESCAN);
        int before = page.code(x, y, z);
        Pos o = page.origin;
        Pos pos = new Pos(o.dimension, o.x + x, o.y + y, o.z + z);
        // The live survey read checks loaded chunk, edit rights, owner, tile identity and facing.
        if (!MachineFaces.present(before) || (before & ~1) != (Survey.sample(player, pos) & ~1))
            return unavailable(Status.RESCAN);
        Object tile = player.worldObj.getChunkFromChunkCoords(pos.x >> 4, pos.z >> 4).chunkTileEntityMap
            .get(new ChunkPosition(pos.x & 15, pos.y, pos.z & 15));
        return tile instanceof BaseMetaTileEntity ? sample((BaseMetaTileEntity) tile) : unavailable(Status.RESCAN);
    }

    private static ProcessProfile sample(BaseMetaTileEntity host) {
        int id = host.getMetaTileID();
        boolean wire = id == MetaTileEntityIDs.WIREMILL_MV.ID || id == MetaTileEntityIDs.WIREMILL_HV.ID;
        if (!wire && id != MetaTileEntityIDs.BENDING_MACHINE_MV.ID && id != MetaTileEntityIDs.BENDING_MACHINE_HV.ID
            || host.getMetaTileEntity()
                .getClass() != MTEBasicMachineWithRecipe.class)
            return unavailable(Status.HOST);
        int voltage = id == MetaTileEntityIDs.WIREMILL_MV.ID || id == MetaTileEntityIDs.BENDING_MACHINE_MV.ID ? 128
            : 512;
        MTEBasicMachineWithRecipe machine = (MTEBasicMachineWithRecipe) host.getMetaTileEntity();
        RecipeMap<?> map = wire ? RecipeMaps.wiremillRecipes : RecipeMaps.benderRecipes;
        if (machine.maxEUInput() != voltage || machine.getRecipeMap() != map
            || machine.mInputSlotCount != 2
            || machine.mOutputItems.length != 1
            || machine.mOutputFluid != null
            || machine.getDrainableStack() != null
            || machine.getFillableStack() != null
            || machine.getStackInSlot(machine.getSpecialSlotIndex()) != null) return unavailable(Status.HOST);
        if (!host.isActive() || !host.isAllowedToWork()
            || machine.mProgresstime < 0
            || machine.mProgresstime >= machine.mMaxProgresstime
            || !BendingRecipe.plain(machine.mOutputItems[0])) return unavailable(Status.START);
        int selector = BendingRecipe.selector(machine);
        ItemStack a = machine.getStackInSlot(machine.getInputSlot());
        ItemStack b = machine.getStackInSlot(machine.getInputSlot() + 1);
        if (selector < 1 || (a == null) == (b == null)) return unavailable(Status.FEED);
        ItemStack feed = a == null ? b : a;
        Row row = BendingRecipe.process(host, feed, selector, map, voltage);
        if (row.state != PatternPage.State.READY || machine.mEUt != row.rate
            || machine.mMaxProgresstime != row.ticks
            || !ItemStack.areItemStacksEqual(machine.mOutputItems[0], row.output)) return unavailable(Status.RECIPE);
        if (feed.stackSize < row.input.stackSize) return unavailable(Status.FEED);
        ItemStack done = machine.getStackInSlot(machine.getOutputSlot());
        int room = Math.min(machine.getInventoryStackLimit(), row.output.getMaxStackSize());
        if (done != null) {
            if (!BendingRecipe.plain(done)) return unavailable(Status.RECIPE);
            room = done.isItemEqual(row.output) ? room - done.stackSize : 0;
        }
        MachineRunway now = MachineRunway.bound(
            row.ticks,
            machine.mProgresstime,
            row.rate,
            host.getStoredEU(),
            machine.getMinimumStoredEU() / 2,
            feed.stackSize / row.input.stackSize,
            room,
            row.output.stackSize);
        if (now == null) return unavailable(Status.RECIPE);
        return new ProcessProfile(
            Status.READY,
            wire,
            voltage,
            selector,
            row.ticks,
            row.rate,
            row.input,
            row.output,
            now);
    }

    void write(PacketBuffer buf) {
        buf.writeByte(status.ordinal());
        if (status != Status.READY) return;
        buf.writeBoolean(wire)
            .writeShort(voltage)
            .writeByte(selector)
            .writeInt(ticks)
            .writeShort(eut);
        PatternPage.writeStack(buf, input);
        PatternPage.writeStack(buf, output);
        buf.writeInt(now.time)
            .writeInt(now.energy)
            .writeInt(now.feed)
            .writeInt(now.space);
    }

    static ProcessProfile read(PacketBuffer buf) {
        if (!buf.isReadable()) return null;
        int code = buf.readUnsignedByte();
        if (code > 0 && code < Status.values().length && !buf.isReadable()) return unavailable(Status.values()[code]);
        if (code != 0 || buf.readableBytes() != 40) return null;
        int wire = buf.readUnsignedByte(), voltage = buf.readUnsignedShort(), selector = buf.readUnsignedByte(),
            ticks = buf.readInt(), eut = buf.readUnsignedShort();
        if (wire > 1 || voltage != 128 && voltage != 512
            || selector < 1
            || selector > 24
            || ticks < 1
            || eut < 1
            || eut > voltage) return null;
        try {
            ItemStack input = PatternPage.readStack(buf), output = PatternPage.readStack(buf);
            if (!BendingRecipe.plain(input) || !BendingRecipe.plain(output) || buf.readableBytes() != 16) return null;
            MachineRunway now = new MachineRunway(buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt());
            int n = output.stackSize;
            if (now.units() < 0 || now.time > 1200 * n
                || now.energy > 32768 * n
                || now.feed < 2 * n
                || now.feed > 65 * n
                || now.space > 64
                || now.time % n != 0
                || now.energy % n != 0
                || now.feed % n != 0
                || now.space % n != 0) return null;
            return new ProcessProfile(Status.READY, wire == 1, voltage, selector, ticks, eut, input, output, now);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
