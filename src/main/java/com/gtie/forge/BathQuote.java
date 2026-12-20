package com.gtie.forge;

import java.nio.charset.StandardCharsets;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtie.domain.IndustrialNetwork.Pos;

/** Slot one specifies an exact, one-input / one-output lot. No hold or debit until confirmation. */
final class BathQuote {

    final Pos tank;
    final ItemStack input, output;
    final FluidStack stock;
    final int perItem;

    BathQuote(Pos tank, ItemStack input, ItemStack output, FluidStack stock, int perItem) {
        this.tank = tank;
        this.input = input.copy();
        this.output = output.copy();
        this.stock = stock.copy();
        this.perItem = perItem;
    }

    int required() {
        return input.stackSize * perItem;
    }

    int available() {
        return Math.min(input.stackSize, stock.amount / perItem);
    }

    boolean canSplit() {
        return available() > 0 && available() < input.stackSize;
    }

    int dispatch(boolean partial) {
        return operations(input.stackSize, stock.amount, perItem, partial);
    }

    static int operations(int requested, int amount, int cost, boolean partial) {
        if (requested < 1 || requested > 64 || amount < 1 || cost < 1 || (long) cost * requested > 32000) return 0;
        int supported = amount / cost;
        if (partial) return supported < requested ? supported : 0;
        return supported >= requested ? requested : 0;
    }

    boolean same(BathQuote other) {
        return other != null && tank.equals(other.tank)
            && perItem == other.perItem
            && stock.isFluidStackIdentical(other.stock)
            && ItemStack.areItemStacksEqual(input, other.input)
            && ItemStack.areItemStacksEqual(output, other.output);
    }

    void write(PacketBuffer buf) {
        byte[] name = stock.getFluid()
            .getName()
            .getBytes(StandardCharsets.UTF_8);
        buf.writeInt(tank.x)
            .writeInt(tank.y)
            .writeInt(tank.z)
            .writeInt(stock.amount)
            .writeInt(perItem)
            .writeByte(name.length)
            .writeBytes(name);
        PatternPage.writeStack(buf, input);
        PatternPage.writeStack(buf, output);
    }

    static BathQuote read(PacketBuffer buf, int dimension) {
        try {
            Pos pos = new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt());
            int amount = buf.readInt(), cost = buf.readInt(), length = buf.readUnsignedByte();
            if (amount <= 0 || cost <= 0 || length == 0 || length > 96) return null;
            byte[] name = new byte[length];
            buf.readBytes(name);
            Fluid fluid = FluidRegistry.getFluid(new String(name, StandardCharsets.UTF_8));
            ItemStack input = PatternPage.readStack(buf), output = PatternPage.readStack(buf);
            if (buf.isReadable() || fluid == null
                || input == null
                || output == null
                || output.stackSize != 1
                || (long) cost * input.stackSize > 32000) return null;
            return new BathQuote(pos, input, output, new FluidStack(fluid, amount), cost);
        } catch (IndexOutOfBoundsException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
