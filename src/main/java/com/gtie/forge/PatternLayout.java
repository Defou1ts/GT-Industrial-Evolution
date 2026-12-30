package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

/** Read-only, physical A slots and proposed active B slots. No pattern NBT, ticket or install operation. */
final class PatternLayout {

    static final int SLOTS = 36;

    enum Status {
        FIT,
        INACTIVE,
        UNSUPPORTED,
        SOURCE,
        TARGET,
        CONFLICT,
        FULL
    }

    static final class Line {

        final int from, to;
        final ItemStack input, output;
        final Status status;

        Line(int from, int to, ItemStack input, ItemStack output, Status status) {
            this.from = from;
            this.to = to;
            this.input = input;
            this.output = output;
            this.status = status;
        }
    }

    final List<Line> lines = new ArrayList<>();
    final int free;
    private int planned;

    PatternLayout(int free) {
        this.free = free;
    }

    int planned() {
        return planned;
    }

    void add(Line line) {
        if (line.status == Status.FIT) planned++;
        lines.add(line);
    }

    void write(PacketBuffer buffer) {
        buffer.writeByte(free)
            .writeByte(lines.size());
        for (Line line : lines) {
            buffer.writeByte(line.from)
                .writeByte(line.to)
                .writeByte(line.status.ordinal());
            PatternPage.writeStack(buffer, line.input);
            PatternPage.writeStack(buffer, line.output);
        }
    }

    static PatternLayout read(PacketBuffer buffer) {
        try {
            int free = buffer.readUnsignedByte(), size = buffer.readUnsignedByte();
            if (free > SLOTS || size > SLOTS) return null;
            PatternLayout plan = new PatternLayout(free);
            int lastSource = -1, lastTarget = -1;
            for (int i = 0; i < size; i++) {
                int from = buffer.readUnsignedByte(), to = buffer.readByte(), code = buffer.readUnsignedByte();
                if (from <= lastSource || from >= SLOTS || code >= Status.values().length) return null;
                lastSource = from;
                Status status = Status.values()[code];
                if (status == Status.FIT) {
                    if (to <= lastTarget || to >= SLOTS || plan.planned >= free) return null;
                    lastTarget = to;
                } else if (to != -1 || status == Status.FULL && plan.planned < free) return null;
                ItemStack input = PatternPage.readStack(buffer), output = PatternPage.readStack(buffer);
                if (status == Status.UNSUPPORTED) {
                    if (input != null || output != null) return null;
                } else if (!BendingRecipe.plain(input) || !BendingRecipe.plain(output)) return null;
                plan.add(new Line(from, to, input, output, status));
            }
            return buffer.isReadable() ? null : plan;
        } catch (IndexOutOfBoundsException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
