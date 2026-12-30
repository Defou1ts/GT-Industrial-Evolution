package com.gtie.forge;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

/** Untrusted NEI search key. No NBT, destination, execution costs or encoded pattern cross from the client. */
final class PatternChoice {

    static final int BYTES = 16;
    final boolean wiremill;
    final int selector;
    final ItemStack input, output;

    private PatternChoice(boolean wiremill, int selector, ItemStack input, ItemStack output) {
        this.wiremill = wiremill;
        this.selector = selector;
        this.input = input.copy();
        this.output = output.copy();
    }

    static PatternChoice of(boolean wiremill, int selector, ItemStack input, ItemStack output) {
        if (selector < 1 || selector > 24 || !BendingRecipe.plain(input) || !BendingRecipe.plain(output)) return null;
        return new PatternChoice(wiremill, selector, input, output);
    }

    boolean matches(PatternPage page) {
        return page != null && page.second == null
            && page.wiremill == wiremill
            && page.selector == selector
            && ItemStack.areItemStacksEqual(input, page.rows[0].input)
            && ItemStack.areItemStacksEqual(output, page.rows[0].output)
            && page.rows[1].state == PatternPage.State.EMPTY
            && page.rows[2].state == PatternPage.State.EMPTY;
    }

    void write(PacketBuffer buf) {
        buf.writeByte(wiremill ? 1 : 0)
            .writeByte(selector);
        PatternPage.writeStack(buf, input);
        PatternPage.writeStack(buf, output);
    }

    static PatternChoice read(PacketBuffer buf) {
        if (buf.readableBytes() != BYTES) return null;
        try {
            int machine = buf.readUnsignedByte();
            if (machine > 1) return null;
            PatternChoice choice = of(
                machine == 1,
                buf.readUnsignedByte(),
                PatternPage.readStack(buf),
                PatternPage.readStack(buf));
            return buf.isReadable() ? null : choice;
        } catch (IndexOutOfBoundsException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
