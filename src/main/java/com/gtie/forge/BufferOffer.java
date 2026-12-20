package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** A bounded choice of physical stacks. The client returns only row numbers and quantities. */
final class BufferOffer {

    static final int SLOTS = 27;
    static final int BATCH = 64;
    final Pos target, branch;
    final boolean emptyInlet;
    final List<Row> rows = new ArrayList<>();

    BufferOffer(Pos target, boolean emptyInlet) {
        this(target, emptyInlet, null);
    }

    BufferOffer(Pos target, boolean emptyInlet, Pos branch) {
        this.branch = branch;
        this.emptyInlet = emptyInlet;
        this.target = target;
    }

    static final class Row {

        final int from, to, stored;
        final ItemStack stack;
        final Row branch;

        Row(int from, int to, ItemStack stack, int stored) {
            this(from, to, stack, stored, null);
        }

        Row(int from, int to, ItemStack stack, int stored, Row branch) {
            this.branch = branch;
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

        final Row second;
        final int extra;

        Selection(Row row, int count) {
            this(row, count, null, 0);
        }

        Selection(Row row, int count, Row second, int extra) {
            this.row = row;
            this.count = count;
            this.second = second;
            this.extra = extra;
        }

        int total() {
            return count + extra;
        }
    }

    // The single-row quotes both name slot zero on an empty inlet. Reserve slot one for the second material.
    int secondSlot(Row first, Row second) {
        if (first.from == second.from || first.stack.isItemEqual(second.stack)) return -1;
        if (first.to != second.to) return second.to;
        return emptyInlet && first.to == 0 && first.stored == 0 && second.stored == 0 ? 1 : -1;
    }

    boolean accepts(Selection choice) {
        if (!rows.contains(choice.row) || choice.count <= 0 || choice.count > choice.row.limit()) return false;
        if (branch != null) return choice.second != null && choice.second == choice.row.branch
            && choice.extra > 0
            && choice.extra <= choice.second.limit()
            && choice.total() <= choice.row.stack.stackSize;
        if (choice.second == null) return choice.extra == 0;
        return rows.contains(choice.second) && choice.extra > 0
            && choice.extra <= choice.second.limit()
            && choice.total() <= BATCH
            && secondSlot(choice.row, choice.second) >= 0;
    }

    Selection request(int id, long revision, PacketBuffer packet) {
        // A split returns one source index and two amounts. Both destinations are fixed by the server.
        if (branch != null) {
            if (id != 3 || packet.readableBytes() != 11 || packet.readLong() != revision) return null;
            int index = packet.readUnsignedByte();
            if (index >= rows.size()) return null;
            Row row = rows.get(index);
            Selection split = new Selection(row, packet.readUnsignedByte(), row.branch, packet.readUnsignedByte());
            return accepts(split) ? split : null;
        }
        // Different IDs prevent a truncated pair from turning into a valid one-material approval.
        if ((id != 1 && id != 2) || packet.readableBytes() != 8 + 2 * id || packet.readLong() != revision) return null;
        int index = packet.readUnsignedByte(), count = packet.readUnsignedByte();
        if (index >= rows.size()) return null;
        int other = id == 2 ? packet.readUnsignedByte() : -1;
        if (other >= rows.size()) return null;
        Selection choice = other < 0 ? new Selection(rows.get(index), count)
            : new Selection(rows.get(index), count, rows.get(other), packet.readUnsignedByte());
        return accepts(choice) ? choice : null;
    }

    void write(PacketBuffer packet) {
        packet.writeInt(target.x)
            .writeInt(target.y)
            .writeInt(target.z)
            .writeBoolean(emptyInlet);
        // Zero is not a valid row count. Single-inlet previews retain their original encoding.
        if (branch != null) packet.writeByte(0)
            .writeInt(branch.x)
            .writeInt(branch.y)
            .writeInt(branch.z);
        packet.writeByte(rows.size());
        for (Row row : rows) {
            packet.writeByte(row.from)
                .writeByte(row.to)
                .writeByte(row.stored);
            if (branch != null) packet.writeByte(row.branch.to)
                .writeByte(row.branch.stored);
            PatternPage.writeStack(packet, row.stack);
        }
    }

    static BufferOffer read(PacketBuffer packet, int dimension) {
        try {
            Pos target = new Pos(dimension, packet.readInt(), packet.readInt(), packet.readInt());
            boolean empty = packet.readBoolean();
            int length = packet.readUnsignedByte();
            Pos branch = null;
            if (length == 0) {
                branch = new Pos(dimension, packet.readInt(), packet.readInt(), packet.readInt());
                if (branch.equals(target) || branch.y != target.y) return null;
                length = packet.readUnsignedByte();
            }
            BufferOffer page = new BufferOffer(target, empty, branch);
            if (length < 1 || length > SLOTS) return null;
            int previous = -1;
            for (int i = 0; i < length; i++) {
                int from = packet.readUnsignedByte(), to = packet.readUnsignedByte(),
                    stored = packet.readUnsignedByte();
                int other = branch == null ? -1 : packet.readUnsignedByte();
                int balance = branch == null ? 0 : packet.readUnsignedByte();
                ItemStack stack = PatternPage.readStack(packet);
                if (from <= previous || from >= SLOTS || to >= SLOTS || !BendingRecipe.plain(stack)) return null;
                Row split = branch == null ? null : new Row(from, other, stack, balance);
                if (split != null && (other >= SLOTS || split.limit() <= 0 || stack.stackSize < 2)) return null;
                Row row = new Row(from, to, stack, stored, split);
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
