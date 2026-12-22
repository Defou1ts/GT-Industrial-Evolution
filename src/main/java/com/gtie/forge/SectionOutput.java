package com.gtie.forge;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.common.tileentities.automation.MTEChestBuffer;

/** Read-only view of the path used by GTItemTransfer.outOfMachine. Never invoke transfer or mark a slot dirty. */
final class SectionOutput {

    enum Path {
        EMPTY,
        UNKNOWN,
        AUTO_OFF,
        FACING,
        EXTRACTION,
        INSERTION,
        FULL,
        PARTIAL,
        OPEN
    }

    static final SectionOutput EMPTY = new SectionOutput(Path.EMPTY, null, 0);
    private static final SectionOutput UNKNOWN = new SectionOutput(Path.UNKNOWN, null, 0);

    final Path path;
    final ItemStack product;
    final int fits;
    // Server-only capacity of each slot for this product on this side. Never sync buffer contents.
    private final int[] room;

    private SectionOutput(Path path, ItemStack product, int fits) {
        this(path, product, fits, null);
    }

    private SectionOutput(Path path, ItemStack product, int fits, int[] room) {
        this.room = room;
        this.path = path;
        this.product = product;
        this.fits = fits;
    }

    static SectionOutput inspect(MTEBasicMachine machine, MTEChestBuffer buffer, ForgeDirection inlet,
        ItemStack pending) {
        int slot = machine.getOutputSlot();
        ItemStack stack = machine.getStackInSlot(slot);
        if (stack == null || stack.stackSize == 0) stack = pending;
        if (stack == null) return EMPTY;
        if (!BendingRecipe.plain(stack)) return UNKNOWN;
        ItemStack product = stack.copy();
        if (!machine.doesAutoOutput()) return new SectionOutput(Path.AUTO_OFF, product, 0);
        ForgeDirection out = inlet.getOpposite();
        if (machine.getBaseMetaTileEntity()
            .getFrontFacing() != out || machine.mMainFacing == out) return new SectionOutput(Path.FACING, product, 0);
        // GT uses the MTE as source, but the adjacent tile as sink. Respect both sided inventories.
        if (!contains(machine.getAccessibleSlotsFromSide(out.ordinal()), slot)
            || !machine.canExtractItem(slot, product.copy(), out.ordinal()))
            return new SectionOutput(Path.EXTRACTION, product, 0);
        return space(buffer, inlet.ordinal(), product);
    }

    private static boolean contains(int[] slots, int slot) {
        for (int candidate : slots) if (slot == candidate) return true;
        return false;
    }

    private static SectionOutput space(MTEChestBuffer buffer, int side, ItemStack product) {
        BaseMetaTileEntity host = (BaseMetaTileEntity) buffer.getBaseMetaTileEntity();
        if (!host.canAccessData() || host.getSizeInventory() != BufferOffer.SLOTS + 1) return UNKNOWN;
        int[] accessible = host.getAccessibleSlotsFromSide(side);
        int[] slots = new int[BufferOffer.SLOTS];
        int fits = 0;
        boolean room = false;
        for (int i = 0; i < slots.length; i++) {
            if (!buffer.isValidSlot(i)) continue;
            ItemStack held = host.getStackInSlot(i);
            if (held != null && (!BendingRecipe.plain(held) || !held.isItemEqual(product))) continue;
            int free = buffer.getStackSizeLimit(i, product) - (held == null ? 0 : held.stackSize);
            if (free <= 0) continue;
            room = true;
            if (!contains(accessible, i) || !host.canInsertItem(i, product.copy(), side)) continue;
            slots[i] = free;
            fits += free;
        }
        if (fits >= product.stackSize) return new SectionOutput(Path.OPEN, product, product.stackSize, slots);
        if (fits > 0) return new SectionOutput(Path.PARTIAL, product, fits);
        return new SectionOutput(room ? Path.INSERTION : Path.FULL, product, 0);
    }

    // Both sides fit independently. Can both stacks be placed without claiming the same space twice?
    boolean competesWith(SectionOutput other) {
        if (room == null || other.room == null) return false;
        int capacity = 0, shared = 0, onlyHere = 0, onlyThere = 0;
        for (int i = 0; i < room.length; i++) {
            int a = room[i], b = other.room[i];
            capacity += Math.max(a, b);
            if (a > 0 && b > 0) shared++;
            else {
                onlyHere += a;
                onlyThere += b;
            }
        }
        // Equal products can merge. For distinct products a shared slot must be empty, and an empty
        // HV Chest Buffer slot holds a whole legal stack. Two shared slots always suffice.
        if (product.isItemEqual(other.product)) return capacity < fits + other.fits;
        return shared == 1 && onlyHere < fits && onlyThere < other.fits;
    }

    boolean valid(int output) {
        if (output == 0) return path == Path.EMPTY && product == null && fits == 0;
        if (path == Path.UNKNOWN) return product == null && fits == 0;
        if (path == Path.EMPTY || !BendingRecipe.plain(product) || product.stackSize != output) return false;
        if (path == Path.OPEN) return fits == output;
        if (path == Path.PARTIAL) return fits > 0 && fits < output;
        return fits == 0;
    }

    void write(PacketBuffer buf, boolean preview) {
        buf.writeByte(path.ordinal())
            .writeByte(fits);
        // The pending result is already in the row. Never send a second copy as physical output.
        PatternPage.writeStack(buf, preview ? null : product);
    }

    static SectionOutput read(PacketBuffer buf, ItemStack preview) {
        int index = buf.readUnsignedByte(), fits = buf.readUnsignedByte();
        if (index >= Path.values().length) throw new IllegalArgumentException();
        Path path = Path.values()[index];
        ItemStack product = PatternPage.readStack(buf);
        if (preview != null) {
            if (product != null) throw new IllegalArgumentException();
            if (path != Path.UNKNOWN) product = preview;
        }
        return new SectionOutput(path, product, fits);
    }
}
