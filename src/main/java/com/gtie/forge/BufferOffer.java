package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** A bounded choice of physical stacks. The client returns only a row number and quantity. */
final class BufferOffer {

    static final int SLOTS = 27;
    final Pos target;
    final List<Row> rows = new ArrayList<>();

    BufferOffer(Pos target) {
        this.target = target;
    }

    static final class Row {

        final int from, to, stored;
        final ItemStack stack;

        Row(int from, int to, ItemStack stack, int stored) {
            this.from = from;
            this.to = to;
            this.stack = stack.copy();
            this.stored = stored;
        }

        int limit() {
            return Math.min(stack.stackSize, Math.min(64, stack.getMaxStackSize()) - stored);
        }

        boolean same(Row other) {
            return other != null && from == other.from
                && to == other.to
                && stored == other.stored
                && ItemStack.areItemStacksEqual(stack, other.stack);
        }
    }

    static final class Selection {

        final Row row;
        final int count;

        Selection(Row row, int count) {
            this.row = row;
            this.count = count;
        }
    }

    Selection request(int id, long revision, PacketBuffer packet) {
        if (id != 1 || packet.readableBytes() != 10 || packet.readLong() != revision) return null;
        int index = packet.readUnsignedByte(), count = packet.readUnsignedByte();
        if (index >= rows.size() || count == 0
            || count > rows.get(index)
                .limit())
            return null;
        return new Selection(rows.get(index), count);
    }

    void write(PacketBuffer packet) {
        packet.writeInt(target.x)
            .writeInt(target.y)
            .writeInt(target.z)
            .writeByte(rows.size());
        for (Row row : rows) {
            packet.writeByte(row.from)
                .writeByte(row.to)
                .writeByte(row.stored);
            PatternPage.writeStack(packet, row.stack);
        }
    }

    static BufferOffer read(PacketBuffer packet, int dimension) {
        try {
            BufferOffer page = new BufferOffer(
                new Pos(dimension, packet.readInt(), packet.readInt(), packet.readInt()));
            int length = packet.readUnsignedByte();
            if (length < 1 || length > SLOTS) return null;
            int previous = -1;
            for (int i = 0; i < length; i++) {
                int from = packet.readUnsignedByte(), to = packet.readUnsignedByte(),
                    stored = packet.readUnsignedByte();
                ItemStack stack = PatternPage.readStack(packet);
                if (from <= previous || from >= SLOTS || to >= SLOTS || !BendingRecipe.plain(stack)) return null;
                Row row = new Row(from, to, stack, stored);
                if (row.limit() <= 0) return null;
                page.rows.add(row);
                previous = from;
            }
            return packet.isReadable() ? null : page;
        } catch (IndexOutOfBoundsException | IllegalArgumentException malformed) {
            return null;
        }
    }
}
