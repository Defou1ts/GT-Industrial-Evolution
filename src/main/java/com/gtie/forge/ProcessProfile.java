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
        RECIPE,
        MISMATCH
    }

    final Status status;
    final boolean wire;
    final int voltage, selector, ticks, eut;
    final ItemStack input, output;
    final MachineRunway now, second;

    private ProcessProfile(Status status, boolean wire, int voltage, int selector, int ticks, int eut, ItemStack input,
        ItemStack output, MachineRunway now, MachineRunway second) {
        this.second = second;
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
        return new ProcessProfile(status, false, 0, 0, 0, 0, null, null, null, null);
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

    // Both profiles come from this server tick. Never pool stock, power or output slots.
    static ProcessProfile inspectPair(EntityPlayer player, SurveyUI.Display display, int x, int y, int z, int bx,
        int by, int bz) {
        if (x == bx && y == by && z == bz) return unavailable(Status.RESCAN);
        ProcessProfile first = inspect(player, display, x, y, z);
        if (first.status != Status.READY) return first;
        ProcessProfile other = inspect(player, display, bx, by, bz);
        if (other.status != Status.READY) return other;
        if (first.wire != other.wire || first.voltage != other.voltage
            || first.selector != other.selector
            || first.ticks != other.ticks
            || first.eut != other.eut
            || !ItemStack.areItemStacksEqual(first.input, other.input)
            || !ItemStack.areItemStacksEqual(first.output, other.output)) return unavailable(Status.MISMATCH);
        return new ProcessProfile(
            Status.READY,
            first.wire,
            first.voltage,
            first.selector,
            first.ticks,
            first.eut,
            first.input,
            first.output,
            first.now,
            other.now);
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
            now,
            null);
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
        now.write(buf);
        if (second != null) second.write(buf);
    }

    static ProcessProfile read(PacketBuffer buf) {
        return read(buf, false);
    }

    static ProcessProfile read(PacketBuffer buf, boolean paired) {
        if (!buf.isReadable()) return null;
        int code = buf.readUnsignedByte();
        if (code > 0 && code < Status.values().length && !buf.isReadable()) return unavailable(Status.values()[code]);
        if (code != 0 || buf.readableBytes() != 24 + (paired ? 2 : 1) * MachineRunway.BYTES) return null;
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
            if (!BendingRecipe.plain(input) || !BendingRecipe.plain(output)) return null;
            MachineRunway now = MachineRunway.read(buf, ticks, eut, output.stackSize);
            MachineRunway second = paired ? MachineRunway.read(buf, ticks, eut, output.stackSize) : null;
            if (now == null || paired && second == null || buf.isReadable()) return null;
            return new ProcessProfile(
                Status.READY,
                wire == 1,
                voltage,
                selector,
                ticks,
                eut,
                input,
                output,
                now,
                second);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
