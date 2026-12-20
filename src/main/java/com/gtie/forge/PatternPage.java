package com.gtie.forge;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** The client sees three plain, server-priced recipes, never the encoded NBT or grid internals. */
final class PatternPage {

    enum State {
        EMPTY,
        UNSUPPORTED,
        CONFLICT,
        FULL,
        MISSING,
        READY
    }

    static final class Row {

        final ItemStack input, output;
        final int rate, ticks;
        final State state;
        final int slot;

        Row(ItemStack input, ItemStack output, int rate, int ticks, State state, int slot) {
            this.input = input;
            this.output = output;
            this.rate = rate;
            this.ticks = ticks;
            this.state = state;
            this.slot = slot;
        }

        Row with(State status, int target) {
            return new Row(input, output, rate, ticks, status, target);
        }

        boolean same(Row other) {
            return state == other.state && slot == other.slot
                && ticks == other.ticks
                && rate == other.rate
                && ItemStack.areItemStacksEqual(input, other.input)
                && ItemStack.areItemStacksEqual(output, other.output);
        }
    }

    final Row[] rows = new Row[3];
    final Pos pos;
    final int selector, blanks;

    PatternPage(Pos pos, int selector, int blanks) {
        this.pos = pos;
        this.selector = selector;
        this.blanks = blanks;
    }

    int count() {
        int ready = 0;
        for (Row row : rows) if (row.state == State.READY) ready++;
        return ready;
    }

    boolean same(PatternPage other) {
        if (other == null || !pos.equals(other.pos) || selector != other.selector || blanks != other.blanks)
            return false;
        for (int i = 0; i < rows.length; i++) if (!rows[i].same(other.rows[i])) return false;
        return true;
    }

    void write(PacketBuffer buf) {
        buf.writeInt(pos.x)
            .writeInt(pos.y)
            .writeInt(pos.z)
            .writeByte(selector)
            .writeByte(blanks);
        for (Row row : rows) {
            buf.writeByte(row.state.ordinal())
                .writeByte(row.slot)
                .writeInt(row.rate)
                .writeInt(row.ticks);
            writeStack(buf, row.input);
            writeStack(buf, row.output);
        }
    }

    private static void writeStack(PacketBuffer buf, ItemStack stack) {
        if (stack == null) buf.writeByte(0);
        else buf.writeByte(stack.stackSize)
            .writeInt(Item.getIdFromItem(stack.getItem()))
            .writeShort(stack.getItemDamage());
    }

    private static ItemStack readStack(PacketBuffer buf) {
        int size = buf.readUnsignedByte();
        if (size == 0) return null;
        Item item = Item.getItemById(buf.readInt());
        int damage = buf.readUnsignedShort();
        if (item == null || size > 64 || damage >= 32767) throw new IllegalArgumentException();
        return new ItemStack(item, size, damage);
    }

    static PatternPage read(PacketBuffer buf, int dimension) {
        try {
            Pos pos = new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt());
            PatternPage page = new PatternPage(pos, buf.readUnsignedByte(), buf.readUnsignedByte());
            if (page.selector < 1 || page.selector > 24 || page.blanks > 64) return null;
            for (int i = 0; i < page.rows.length; i++) {
                State state = State.values()[buf.readUnsignedByte()];
                int slot = buf.readByte(), rate = buf.readInt(), ticks = buf.readInt();
                ItemStack input = readStack(buf), output = readStack(buf);
                if (state == State.READY && (slot < 0 || slot >= 36)) return null;
                if (state != State.READY && slot != -1) return null;
                if (state == State.EMPTY || state == State.UNSUPPORTED) {
                    if (input != null || output != null || rate != 0 || ticks != 0) return null;
                } else if (input == null || output == null || ticks <= 0 || rate <= 0 || rate > 128) return null;
                page.rows[i] = new Row(input, output, rate, ticks, state, slot);
            }
            return !buf.isReadable() && page.count() <= page.blanks ? page : null;
        } catch (IndexOutOfBoundsException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
